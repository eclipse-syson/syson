/*******************************************************************************
 * Copyright (c) 2024, 2026 Obeo.
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Obeo - initial API and implementation
 *******************************************************************************/
package org.eclipse.syson.sysml.metamodel.services.textual;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.syson.sysml.AttributeDefinition;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureChaining;
import org.eclipse.syson.sysml.NamespaceImport;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.PerformActionUsage;
import org.eclipse.syson.sysml.RequirementDefinition;
import org.eclipse.syson.sysml.RequirementUsage;
import org.eclipse.syson.sysml.VerificationCaseUsage;
import org.eclipse.syson.sysml.VisibilityKind;
import org.eclipse.syson.sysml.metamodel.services.textual.utils.FileNameDeresolver;
import org.eclipse.syson.sysml.util.ModelBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Test class for {@link FileNameDeresolver}.
 *
 * @author Arthur Daussy
 */
public class FileNameDeresolverTest {

    private static final String P2_DEF2 = "p2::def2";

    private static final String DEF1 = "def1";

    private static final String P1X1_P1X1X1_DEF1X1X1 = "p1x1::p1x1x1::def1x1x1";

    private static final String P1_1 = "p1x1";

    private static final String P2 = "p2";

    private static final String P1 = "p1";

    private static final String PART_DEF2 = "PartDef2";

    private static final String PART_DEF1 = "PartDef1";

    private ModelBuilder builder;

    @BeforeEach
    public void setUp() {
        this.builder = new ModelBuilder();
    }

    @Test
    public void directOnwendMember() {
        Package p1 = this.builder.createWithName(Package.class, P1);
        PartDefinition partDef1 = this.builder.createInWithName(PartDefinition.class, p1, PART_DEF1);
        assertEquals(PART_DEF1, this.getDeresolvedName(partDef1, partDef1));
    }

    /**
     * A retained inherited homonym must not prevent using a resolvable relative name through its declaring type.
     */
    @Test
    public void inheritedHomonymUsesResolvableQualification() {
        var root = this.builder.createRootNamespace();
        var pack = this.builder.createInWithName(Package.class, root, "Root");
        var source = this.builder.createInWithName(Package.class, pack, "Source");
        var base = this.builder.createInWithName(PartDefinition.class, source, "Base");
        var inherited = this.builder.createInWithName(AttributeUsage.class, base, "value");
        var context = this.builder.createInWithName(PartUsage.class, pack, "context");
        this.builder.setType(context, base);
        var owned = this.builder.createInWithName(AttributeUsage.class, context, "value");
        this.builder.addSubsetting(owned, inherited);
        String expected = "Source::Base::value";

        assertEquals(expected, this.getDeresolvedName(inherited, owned.getOwnedSubsetting().getFirst()));
        assertEquals(inherited, context.resolve(expected).getMemberElement());
        assertEquals(List.of(inherited), context.getInheritedFeature());
    }

    /**
     * A feature chain inherits the members of its last feature: under {@code verify spec.req}, a redefinition names
     * the {@code massActual} that {@code req} redefines by its simple name.
     */
    @Test
    public void memberInheritedThroughFeatureChain() {
        var root = this.builder.createRootNamespace();
        var pack = this.builder.createInWithName(Package.class, root, "P");
        var requirementDefinition = this.builder.createInWithName(RequirementDefinition.class, pack, "R");
        var massActual = this.builder.createInWithName(AttributeUsage.class, requirementDefinition, "massActual");
        var spec = this.builder.createInWithName(PartUsage.class, pack, "spec");
        var req = this.builder.createInWithName(RequirementUsage.class, spec, "req");
        this.builder.setType(req, requirementDefinition);
        var reqMassActual = this.builder.createInWithName(AttributeUsage.class, req, null);
        this.builder.addRedefinition(reqMassActual, massActual);
        var verified = this.builder.createInWithName(RequirementUsage.class, pack, null);
        this.builder.addReferenceSubsetting(verified, this.builder.createFeatureChaining(spec, req));
        var redefining = this.builder.createInWithName(AttributeUsage.class, verified, null);
        this.builder.addRedefinition(redefining, reqMassActual);

        assertEquals("massActual", this.getDeresolvedName(reqMassActual, redefining.getOwnedRedefinition().getFirst()));
    }

    /**
     * A segment after a dot is looked up in the feature before it, never in the enclosing scopes: in
     * {@code a.nested::val}, {@code nested::val} names the {@code val} of {@code nested}, not the {@code val} of the
     * type of {@code a}. When that feature binds the simple name of the target to another feature, the qualified name
     * is written: it does not resolve there, so reading the text back reports the reference instead of binding it to
     * that other feature.
     */
    @Test
    @DisplayName("GIVEN feature chain segments after the first, WHEN naming them, THEN the name is a path from the feature before them that designates them")
    public void navigatedSegmentIsNamedFromThePrecedingFeature() {
        var root = this.builder.createRootNamespace();
        var pack = this.builder.createInWithName(Package.class, root, "P");
        var type = this.builder.createInWithName(PartDefinition.class, pack, "A");
        var nested = this.builder.createInWithName(PartUsage.class, type, "nested");
        var nestedValue = this.builder.createInWithName(AttributeUsage.class, nested, "val");
        this.builder.createInWithName(AttributeUsage.class, type, "val");
        var other = this.builder.createInWithName(PartDefinition.class, pack, "Other");
        var otherValue = this.builder.createInWithName(AttributeUsage.class, other, "val");
        var a = this.builder.createInWithName(PartUsage.class, pack, "a");
        this.builder.setType(a, type);
        var nestedResult = this.builder.createInWithName(AttributeUsage.class, pack, "nestedResult");
        this.builder.addSubsetting(nestedResult, this.builder.createFeatureChaining(a, nestedValue));
        var otherResult = this.builder.createInWithName(AttributeUsage.class, pack, "otherResult");
        this.builder.addSubsetting(otherResult, this.builder.createFeatureChaining(a, otherValue));

        assertEquals("nested::val", this.getDeresolvedName(nestedValue, this.lastChaining(nestedResult)));
        assertEquals("P::Other::val", this.getDeresolvedName(otherValue, this.lastChaining(otherResult)));
    }

    /**
     * Each level of an import diamond doubles the paths to a member that all its packages import, but adds no
     * candidate for its name: the member is listed once, so naming it costs as much through forty levels as through
     * two.
     */
    @Test
    @DisplayName("GIVEN forty levels of import diamonds, WHEN naming a member they all import, THEN it is named by its simple name in bounded time")
    public void importDiamondsListAMemberOnce() {
        var root = this.builder.createRootNamespace();
        var library = this.builder.createInWithName(Package.class, root, "Lib");
        var x = this.builder.createInWithName(PartDefinition.class, library, "X");
        Package left = this.importingPackage(root, "Left0", VisibilityKind.PUBLIC, library);
        Package right = this.importingPackage(root, "Right0", VisibilityKind.PUBLIC, library);
        for (int level = 1; level <= 40; level++) {
            Package nextLeft = this.importingPackage(root, "Left" + level, VisibilityKind.PUBLIC, left, right);
            right = this.importingPackage(root, "Right" + level, VisibilityKind.PUBLIC, left, right);
            left = nextLeft;
        }
        var client = this.importingPackage(root, "Client", VisibilityKind.PRIVATE, left);
        var use = this.builder.createInWithName(PartDefinition.class, client, "Use");
        this.builder.addSubclassification(use, x);

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertEquals("X", this.getDeresolvedName(x, use.getOwnedSubclassification().getFirst())));
    }

    /**
     * Name conflicts require qualification, but a resolvable relative path does not need its root namespace prefix.
     */
    @Test
    public void checkNameCollision() {
        /**
         * <pre>
         * package Root {
         *   public import Lib1::*;
         *   package p1 {
         *       ref attribute mass :> Lib2::mass; // Needs qualified name since the attribute hides the imported element
         *
         *   }
         *   package p2 {
         *      ref attribute mass2 :> mass; // No need for qualified name since mass is directly visible
         *   }
         *   package p3 {
         *       part def Part1;
         *       ref attribute mass; // Needs qualified name since the attribute p3::mass hides the imported element
         *       package p3x1 {
         *           ref attribute mass2 :> Lib2::mass; // Needs qualified name since the attribute p3::mass hides the imported element
         *           part Part1 : p3::Part1; // We need qualified name because Part1 usage conflict with Part1 definition
         *   }
         *       }
         * }
         *
         * package Lib1 {
         *    public import Lib2::*;
         * }
         *
         * package Lib2 {
         *    attribute mass;
         * }
         * </pre>
         */

        Package lib2 = this.builder.createWithName(Package.class, "Lib2");
        PartDefinition massAttr = this.builder.createInWithName(PartDefinition.class, lib2, "mass");

        Package lib1 = this.builder.createWithName(Package.class, "Lib1");
        NamespaceImport import1 = this.builder.createIn(NamespaceImport.class, lib1);
        import1.setImportedNamespace(lib2);
        import1.setVisibility(VisibilityKind.PUBLIC);

        Package root = this.builder.createWithName(Package.class, "Root");
        NamespaceImport import2 = this.builder.createIn(NamespaceImport.class, root);
        import2.setImportedNamespace(lib1);
        import2.setVisibility(VisibilityKind.PUBLIC);

        Package p1 = this.builder.createInWithName(Package.class, root, "p1");
        PartDefinition p1Mass = this.builder.createInWithName(PartDefinition.class, p1, "mass");
        this.builder.addSubclassification(p1Mass, massAttr);

        Package p2 = this.builder.createInWithName(Package.class, root, "p2");
        PartDefinition p2Mass = this.builder.createInWithName(PartDefinition.class, p2, "mass2");
        this.builder.addSubclassification(p2Mass, massAttr);

        Package p3 = this.builder.createInWithName(Package.class, root, "p3");
        AttributeUsage p3Mass = this.builder.createInWithName(AttributeUsage.class, p3, "mass");

        PartDefinition part1Def = this.builder.createInWithName(PartDefinition.class, p3, "Part1");

        Package p3x1 = this.builder.createInWithName(Package.class, p3, "p3x1");
        PartDefinition p3x1Mass = this.builder.createInWithName(PartDefinition.class, p3x1, "mass2");
        this.builder.addSubclassification(p3x1Mass, massAttr);

        PartUsage part1Usage = this.builder.createInWithName(PartUsage.class, p3x1, "Part1");
        this.builder.setType(part1Usage, part1Def);

        // Needs qualified name since the attribute p1::mass hides the imported element
        assertEquals("Lib2::mass", this.getDeresolvedName(massAttr, p1Mass));
        // // No need for qualified name since mass is directly visible
        assertEquals("mass", this.getDeresolvedName(massAttr, p2Mass));
        // // Needs qualified name since the attribute p3::mass hides the imported element
        assertEquals("Lib2::mass", this.getDeresolvedName(massAttr, p3Mass));
        // Needs qualified name since the attribute p3::mass hides the imported element
        assertEquals("Lib2::mass", this.getDeresolvedName(massAttr, p3x1Mass));
        // Need qualified name cause name conflict
        assertEquals("p3::Part1", this.getDeresolvedName(part1Def, part1Usage));
        assertEquals(part1Def, part1Usage.getOwningNamespace().resolve("p3::Part1").getMemberElement());
    }

    @Test
    public void deresolutionWithNameEscaping() {
        /**
         * <pre>
         * package p1 {
                attribute 'Attr 1';
                attribute 'Attr 2' :> 'Attr 1';
                attribute 'Attr-3';
                attribute attr4 :> 'Attr-3';
            }
         * </pre>
         */

        Package p1 = this.builder.createWithName(Package.class, P1);

        AttributeDefinition attr1 = this.builder.createInWithName(AttributeDefinition.class, p1, "Attr 1");
        AttributeDefinition attr2 = this.builder.createInWithName(AttributeDefinition.class, p1, "Attr 2");
        AttributeDefinition attr3 = this.builder.createInWithName(AttributeDefinition.class, p1, "Attr-3");
        AttributeDefinition attr4 = this.builder.createInWithName(AttributeDefinition.class, p1, "Attr4");

        this.builder.addSubclassification(attr2, attr1);
        this.builder.addSubclassification(attr4, attr3);

        assertEquals("'Attr 1'", this.getDeresolvedName(attr1, attr2));
        assertEquals("'Attr-3'", this.getDeresolvedName(attr3, attr4));
    }

    @Test
    public void transitiveMemberNameResolution() {
        Package p1 = this.builder.createWithName(Package.class, P1);
        PartDefinition partDef1 = this.builder.createInWithName(PartDefinition.class, p1, "def1");

        Package p2 = this.builder.createWithName(Package.class, "p2");

        NamespaceImport nmImport0 = this.builder.createIn(NamespaceImport.class, p2);
        nmImport0.setImportedNamespace(p1);
        nmImport0.setVisibility(VisibilityKind.PUBLIC);

        Package p3 = this.builder.createWithName(Package.class, "p3");
        NamespaceImport nmImport = this.builder.createIn(NamespaceImport.class, p3);
        nmImport.setImportedNamespace(p2);
        nmImport.setVisibility(VisibilityKind.PUBLIC);

        PartDefinition partDef3 = this.builder.createInWithName(PartDefinition.class, p3, "def3");

        this.builder.addSubclassification(partDef3, partDef1);
        /**
         * <pre>
         * package p1 {
                part def def1;

            }

            package p2 {
                public import p1::*;
            }

            package p3 {
                public import p2::*;
                part def def3 :> def1;

            }
         * </pre>
         */
        assertEquals("def1", this.getDeresolvedName(partDef1, partDef3));
    }

    @Test
    public void directImportedMember() {

        Package p1 = this.builder.createWithName(Package.class, P1);
        PartDefinition partDef1 = this.builder.createInWithName(PartDefinition.class, p1, PART_DEF1);

        Package p2 = this.builder.createWithName(Package.class, P2);
        PartDefinition partDef2 = this.builder.createInWithName(PartDefinition.class, p2, PART_DEF2);
        this.builder.addSubclassification(partDef2, partDef1);

        // No import
        /**
         * <pre>
         * package p1 {
         *       part def PartDef1;
         *  }
         *
         *  package p2 {
         *      part def PartDef2 :> p1::PartDef1;
         *  }
         * </pre>
         */
        assertEquals("p1::PartDef1", this.getDeresolvedName(partDef1, partDef2));

        // Add import
        /**
         * <pre>
         * package p1 {
         *       part def PartDef1;
         *  }
         *
         *  package p2 {
         *      import p1::*;
         *      part def PartDef2 :> PartDef1;
         *  }
         * </pre>
         */
        this.builder.createIn(NamespaceImport.class, p2).setImportedNamespace(p1);
        assertEquals(PART_DEF1, this.getDeresolvedName(partDef1, partDef2));

    }

    @Test
    public void directNestedPackage() {
        Package p1 = this.builder.createWithName(Package.class, P1);
        Package p1x1 = this.builder.createWithName(Package.class, P1_1);
        PartDefinition partDef1 = this.builder.createInWithName(PartDefinition.class, p1x1, PART_DEF1);

        Package p2 = this.builder.createWithName(Package.class, P2);
        PartDefinition partDef2 = this.builder.createInWithName(PartDefinition.class, p2, PART_DEF2);
        this.builder.addSubclassification(partDef2, partDef1);
        this.builder.createIn(NamespaceImport.class, p2).setImportedNamespace(p1);

        /**
         * <pre>
         * package p1 {
                package p1x1 {
                    part def PartDef1;
                }
            }

            package p2 {
                import p1::*;
                part def PartDef2 :> p1x1::PartDef1;
            }
         * </pre>
         */

        assertEquals("p1x1::PartDef1", this.getDeresolvedName(partDef1, partDef2));

    }

    @Test
    public void recursiveImportNestedPackage() {
        Package p1 = this.builder.createWithName(Package.class, P1);
        Package p1x1 = this.builder.createInWithName(Package.class, p1, P1_1);
        PartDefinition partDef1 = this.builder.createInWithName(PartDefinition.class, p1x1, PART_DEF1);

        Package p2 = this.builder.createWithName(Package.class, P2);
        PartDefinition partDef2 = this.builder.createInWithName(PartDefinition.class, p2, PART_DEF2);
        this.builder.addSubclassification(partDef2, partDef1);
        NamespaceImport nmImpot = this.builder.createIn(NamespaceImport.class, p2);
        nmImpot.setImportedNamespace(p1);
        nmImpot.setIsRecursive(true);

        /**
         * <pre>
         * package p1 {
                package p1x1 {
                    part def PartDef1;
                }
            }

            package p2 {
                import p1::*::**;
                part def PartDef2 :> PartDef1;
            }
         * </pre>
         */

        assertEquals(PART_DEF1, this.getDeresolvedName(partDef1, partDef2));

    }

    @Test
    public void recursiveImport() {
        Package p1 = this.builder.createWithName(Package.class, P1);
        Package p1x1 = this.builder.createInWithName(Package.class, p1, P1_1);
        PartDefinition partDef1 = this.builder.createInWithName(PartDefinition.class, p1x1, PART_DEF1);

        Package p2 = this.builder.createWithName(Package.class, P2);
        NamespaceImport nmImport = this.builder.createIn(NamespaceImport.class, p2);
        nmImport.setImportedNamespace(p1);
        nmImport.setIsRecursive(true);
        nmImport.setVisibility(VisibilityKind.PUBLIC);

        Package p3 = this.builder.createWithName(Package.class, "P3");
        NamespaceImport nmImport2 = this.builder.createIn(NamespaceImport.class, p3);
        nmImport2.setImportedNamespace(p2);
        nmImport2.setIsRecursive(true);
        nmImport2.setVisibility(VisibilityKind.PUBLIC);

        PartDefinition partDef3 = this.builder.createInWithName(PartDefinition.class, p3, "PartDef3");
        this.builder.addSubclassification(partDef3, partDef1);

        /**
         * <pre>
         * package p1 {
                package p1x1 {
                    part def PartDef1;
                }
            }

            package p2 {
                public import p1::*::**;
            }

            package 3 {
                public import p2::*::**;
                part def PartDef3 :> PartDef1;
            }
         * </pre>
         */

        assertEquals(PART_DEF1, this.getDeresolvedName(partDef1, partDef3));

        p3.getOwnedRelationship().remove(nmImport2);
        assertEquals("p1::p1x1::PartDef1", this.getDeresolvedName(partDef1, partDef3));
    }

    @Test
    public void noImport() {
        var model = new TestModel();
        // Descendant
        assertEquals(P1X1_P1X1X1_DEF1X1X1, this.getDeresolvedName(model.def1x1x1, model.def1));
        assertEquals("p1x1::def1x1", this.getDeresolvedName(model.def1x1, model.def1));
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1));

        // In sibling package
        assertEquals(P2_DEF2, this.getDeresolvedName(model.def2, model.def1));
        assertEquals("p2::p2x1::def2x1", this.getDeresolvedName(model.def2x1, model.def1));
        assertEquals("p2::p2x1::p2x1x1::def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1));

        // Ancestor
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1x1x1));
        assertEquals("def1x1", this.getDeresolvedName(model.def1x1, model.def1x1x1));
        assertEquals("def1x1x1", this.getDeresolvedName(model.def1x1x1, model.def1x1x1));

        // In sibling ancestor
        assertEquals("p1x2::p1x2x1::def1x2x1", this.getDeresolvedName(model.def1x2x1, model.def1x1x1));
        assertEquals("p1x2::def1x2", this.getDeresolvedName(model.def1x2, model.def1x1x1));

        // In another package
        assertEquals("p2::p2x1::p2x1x1::def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1x1x1));
        assertEquals("p2::p2x1::def2x1", this.getDeresolvedName(model.def2x1, model.def1x1x1));
        assertEquals(P2_DEF2, this.getDeresolvedName(model.def2, model.def1x1x1));

    }

    @DisplayName("Check name deresolution with feature with implicite name")
    @Test
    public void implicitNameWithConflict() {
        /**
         * <pre>
         *  package p1 {
         *
         *      package p1x1 {
         *          verification v1;
         *      }
         *
         *      part pu1 {
         *          perform v1;
         *       }
         *  }
         * </pre>
         */

        Package p1 = this.builder.createWithName(Package.class, "p1");

        Package p1x1 = this.builder.createInWithName(Package.class, p1, "p1x1");

        VerificationCaseUsage verif = this.builder.createInWithName(VerificationCaseUsage.class, p1x1, "v1");

        PartUsage partUsage = this.builder.createInWithName(PartUsage.class, p1, "pu1");

        PerformActionUsage performAction = this.builder.createInWithName(PerformActionUsage.class, partUsage, null);

        this.builder.addReferenceSubsetting(performAction, verif);

        assertEquals("p1x1::v1", this.getDeresolvedName(verif, performAction));

        /*
         * We now add an import in p1 to p1x1 which makes v1 directly accessible from the perform action. Meaning that
         * we should normally could use directly "v1" to reference the verification. However the specificity of this
         * test is that the perform action is also named "v1" using the effectiveName rules of the PerformAction. In
         * such case it should create a name conflict forcing us to use "p1x1:v1" to reference the verification.
         * However, since the name of the perform action is "derived" we want to allows the "v1" to be resolved
         * against the verification.
         */

        /**
         * <pre>
         *  package p1 {
         *      public import p1x1::*;
         *
         *      package p1x1 {
         *          verification v1;
         *      }
         *
         *      part pu1 {
         *          perform v1;
         *       }
         *  }
         * </pre>
         */
        NamespaceImport namespaceImport = this.builder.createIn(NamespaceImport.class, p1);
        namespaceImport.setImportedNamespace(p1x1);
        namespaceImport.setVisibility(VisibilityKind.PUBLIC);

        assertEquals("v1", this.getDeresolvedName(performAction, performAction));
        assertEquals("v1", this.getDeresolvedName(verif, performAction));
    }

    @DisplayName("Check the deresolved names with a NamespaceImport at root level")
    @Test
    public void importRootNamespaceImpot() {

        var model = new TestModel();

        // Import P2 in P1
        NamespaceImport namespaceImport = this.builder.createIn(NamespaceImport.class, model.p1);
        namespaceImport.setImportedNamespace(model.p2);
        namespaceImport.setVisibility(VisibilityKind.PUBLIC);

        // Descendant
        assertEquals(P1X1_P1X1X1_DEF1X1X1, this.getDeresolvedName(model.def1x1x1, model.def1));
        assertEquals("p1x1::def1x1", this.getDeresolvedName(model.def1x1, model.def1));
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1));

        // In sibling package
        assertEquals("def2", this.getDeresolvedName(model.def2, model.def1));
        assertEquals("p2x1::def2x1", this.getDeresolvedName(model.def2x1, model.def1));
        assertEquals("p2x1::p2x1x1::def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1));

        // Ancestor
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1x1x1));
        assertEquals("def1x1", this.getDeresolvedName(model.def1x1, model.def1x1x1));
        assertEquals("def1x1x1", this.getDeresolvedName(model.def1x1x1, model.def1x1x1));

        // In sibling ancestor
        assertEquals("p1x2::p1x2x1::def1x2x1", this.getDeresolvedName(model.def1x2x1, model.def1x1x1));
        assertEquals("p1x2::def1x2", this.getDeresolvedName(model.def1x2, model.def1x1x1));

        // In another package
        assertEquals("p2x1::p2x1x1::def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1x1x1));
        assertEquals("p2x1::def2x1", this.getDeresolvedName(model.def2x1, model.def1x1x1));
        assertEquals("def2", this.getDeresolvedName(model.def2, model.def1x1x1));

    }

    @DisplayName("Check the deresolved names with a NamespaceImport at root level with recursive import")
    @Test
    public void importRootRecursiveNamespaceImpot() {

        var model = new TestModel();

        // Import P2 in P1
        NamespaceImport namespaceImport = this.builder.createIn(NamespaceImport.class, model.p1);
        namespaceImport.setImportedNamespace(model.p2);
        namespaceImport.setIsRecursive(true);
        namespaceImport.setVisibility(VisibilityKind.PUBLIC);

        // Descendant
        assertEquals(P1X1_P1X1X1_DEF1X1X1, this.getDeresolvedName(model.def1x1x1, model.def1));
        assertEquals("p1x1::def1x1", this.getDeresolvedName(model.def1x1, model.def1));
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1));

        // In sibling package
        assertEquals("def2", this.getDeresolvedName(model.def2, model.def1));
        assertEquals("def2x1", this.getDeresolvedName(model.def2x1, model.def1));
        assertEquals("def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1));

        // Ancestor
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1x1x1));
        assertEquals("def1x1", this.getDeresolvedName(model.def1x1, model.def1x1x1));
        assertEquals("def1x1x1", this.getDeresolvedName(model.def1x1x1, model.def1x1x1));

        // In sibling ancestor
        assertEquals("p1x2::p1x2x1::def1x2x1", this.getDeresolvedName(model.def1x2x1, model.def1x1x1));
        assertEquals("p1x2::def1x2", this.getDeresolvedName(model.def1x2, model.def1x1x1));

        // In another package
        assertEquals("def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1x1x1));
        assertEquals("def2x1", this.getDeresolvedName(model.def2x1, model.def1x1x1));
        assertEquals("def2", this.getDeresolvedName(model.def2, model.def1x1x1));

    }

    @DisplayName("Check the deresolved name with a NamespaceImport in intermediate level")
    @Test
    public void importInterNamespaceImpot() {

        var model = new TestModel();

        // Import P2 in P1
        NamespaceImport namespaceImport = this.builder.createIn(NamespaceImport.class, model.p1x1);
        namespaceImport.setImportedNamespace(model.p2x1);
        namespaceImport.setVisibility(VisibilityKind.PUBLIC);

        // Descendant
        assertEquals(P1X1_P1X1X1_DEF1X1X1, this.getDeresolvedName(model.def1x1x1, model.def1));
        assertEquals(P1X1_P1X1X1_DEF1X1X1, this.getDeresolvedName(model.def1x1x1, model.def1));
        assertEquals("p1x1::def1x1", this.getDeresolvedName(model.def1x1, model.def1));

        // In sibling package
        assertEquals(P2_DEF2, this.getDeresolvedName(model.def2, model.def1));
        assertEquals("p2::p2x1::def2x1", this.getDeresolvedName(model.def2x1, model.def1));
        assertEquals("p2::p2x1::p2x1x1::def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1));

        // Ancestor
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1x1x1));
        assertEquals("def1x1", this.getDeresolvedName(model.def1x1, model.def1x1x1));
        assertEquals("def1x1x1", this.getDeresolvedName(model.def1x1x1, model.def1x1x1));

        // In sibling ancestor
        assertEquals("p1x2::p1x2x1::def1x2x1", this.getDeresolvedName(model.def1x2x1, model.def1x1x1));
        assertEquals("p1x2::def1x2", this.getDeresolvedName(model.def1x2, model.def1x1x1));

        // In another package
        assertEquals("p2x1x1::def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1x1x1));
        assertEquals("def2x1", this.getDeresolvedName(model.def2x1, model.def1x1x1));
        assertEquals(P2_DEF2, this.getDeresolvedName(model.def2, model.def1x1x1));

    }

    @DisplayName("Check the deresolved names with a NamespaceImport in intermediate level with recursive import")
    @Test
    public void importInterRecursiveNamespaceImpot() {

        var model = new TestModel();

        // Import P2 in P1
        NamespaceImport namespaceImport = this.builder.createIn(NamespaceImport.class, model.p1x1);
        namespaceImport.setImportedNamespace(model.p2x1);
        namespaceImport.setIsRecursive(true);
        namespaceImport.setVisibility(VisibilityKind.PUBLIC);

        // Descendant
        assertEquals(P1X1_P1X1X1_DEF1X1X1, this.getDeresolvedName(model.def1x1x1, model.def1));
        assertEquals(P1X1_P1X1X1_DEF1X1X1, this.getDeresolvedName(model.def1x1x1, model.def1));
        assertEquals("p1x1::def1x1", this.getDeresolvedName(model.def1x1, model.def1));

        // In sibling package but no import
        assertEquals(P2_DEF2, this.getDeresolvedName(model.def2, model.def1));
        assertEquals("p2::p2x1::def2x1", this.getDeresolvedName(model.def2x1, model.def1));
        assertEquals("p2::p2x1::p2x1x1::def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1));

        // Ancestor
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def1x1x1));
        assertEquals("def1x1", this.getDeresolvedName(model.def1x1, model.def1x1x1));
        assertEquals("def1x1x1", this.getDeresolvedName(model.def1x1x1, model.def1x1x1));

        // In sibling ancestor
        assertEquals("p1x2::p1x2x1::def1x2x1", this.getDeresolvedName(model.def1x2x1, model.def1x1x1));
        assertEquals("p1x2::def1x2", this.getDeresolvedName(model.def1x2, model.def1x1x1));

        // In another package with import of p2x1
        assertEquals("def2x1x1", this.getDeresolvedName(model.def2x1x1, model.def1x1x1));
        assertEquals("def2x1", this.getDeresolvedName(model.def2x1, model.def1x1x1));
        assertEquals(P2_DEF2, this.getDeresolvedName(model.def2, model.def1x1x1));

    }

    @DisplayName("Check the deresolved names with a private NamespaceImport in parent")
    @Test
    public void importAncestorVisibility() {

        var model = new TestModel();

        // import P1 in P2
        NamespaceImport namespaceImport = this.builder.createIn(NamespaceImport.class, model.p2);
        namespaceImport.setImportedNamespace(model.p1);
        namespaceImport.setIsRecursive(false);
        namespaceImport.setVisibility(VisibilityKind.PRIVATE);

        // create part in P2
        assertEquals(DEF1, this.getDeresolvedName(model.def1, model.def2x1));
    }

    /** Creates a package importing all the members of the given packages, with the given import visibility. */
    private Package importingPackage(Element parent, String name, VisibilityKind visibility, Package... importedPackages) {
        Package importing = this.builder.createInWithName(Package.class, parent, name);
        for (Package imported : importedPackages) {
            NamespaceImport namespaceImport = this.builder.createIn(NamespaceImport.class, importing);
            namespaceImport.setImportedNamespace(imported);
            namespaceImport.setVisibility(visibility);
        }
        return importing;
    }

    /** Returns the last feature chaining of the feature chain that a feature subsets. */
    private FeatureChaining lastChaining(Feature feature) {
        return feature.getOwnedSubsetting().getFirst().getSubsettedFeature().getOwnedFeatureChaining().getLast();
    }

    private String getDeresolvedName(Element toDeresolve, Element context) {
        return new FileNameDeresolver().getDeresolvedName(toDeresolve, context);
    }

    /**
     * <pre>
     * package p1 {
            part def1;
            package p1x1 {
                part def1x1;
                package p1x1x1 {
                    part def def1x1x1;
                }
            }

            package p1x2 {
                part def def1x2;
                package p1x2x1 {
                    part def def1x2x1;
                }
            }
        }

        package p2 {
            part def def2;
            package p2x1 {
                part def def2x1;
                package p2x1x1 {
                    part def def2x1x1;
                }
            }
        }
     * </pre>
     *
     * @author Arthur Daussy
     */
    private static final class TestModel {

        private final ModelBuilder builder = new ModelBuilder();

        private Package p1;

        private Package p1x1;

        private Package p1x2;

        private Package p2;

        private Package p2x1;

        private PartDefinition def1;

        private PartDefinition def1x1;

        private PartDefinition def1x1x1;

        private PartDefinition def1x2;

        private PartDefinition def1x2x1;

        private PartDefinition def2;

        private PartDefinition def2x1;

        private PartDefinition def2x1x1;

        private TestModel() {
            this.build();
        }

        private void build() {

            this.p1 = this.createPackageAndPartDef("1", null, this::setDef1);
            this.p1x1 = this.createPackageAndPartDef("1x1", this.p1, this::setDef1x1);
            this.createPackageAndPartDef("1x1x1", this.p1x1, this::setDef1x1x1);

            this.p1x2 = this.createPackageAndPartDef("1x2", this.p1, this::setDef1x2);
            this.createPackageAndPartDef("1x2x1", this.p1x2, this::setDef1x2x1);

            this.p2 = this.createPackageAndPartDef("2", null, this::setDef2);
            this.p2x1 = this.createPackageAndPartDef("2x1", this.p2, this::setDef2x1);
            this.createPackageAndPartDef("2x1x1", this.p2x1, this::setDef2x1x1);

        }

        private Package createPackageAndPartDef(String name, Element parent, Consumer<PartDefinition> consumer) {
            Package pack = this.builder.createInWithName(Package.class, parent, "p" + name);
            PartDefinition def = this.builder.createInWithName(PartDefinition.class, pack, "def" + name);
            consumer.accept(def);

            return pack;
        }

        private void setDef1(PartDefinition def1) {
            this.def1 = def1;
        }

        private void setDef1x1(PartDefinition def1x1) {
            this.def1x1 = def1x1;
        }

        private void setDef1x1x1(PartDefinition def1x1x1) {
            this.def1x1x1 = def1x1x1;
        }

        private void setDef1x2(PartDefinition def1x2) {
            this.def1x2 = def1x2;
        }

        private void setDef1x2x1(PartDefinition def1x2x1) {
            this.def1x2x1 = def1x2x1;
        }

        private void setDef2(PartDefinition def2) {
            this.def2 = def2;
        }

        private void setDef2x1(PartDefinition def2x1) {
            this.def2x1 = def2x1;
        }

        private void setDef2x1x1(PartDefinition def2x1x1) {
            this.def2x1x1 = def2x1x1;
        }

    }
}
