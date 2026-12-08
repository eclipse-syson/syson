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
package org.eclipse.syson.sysml.impl;

import static org.eclipse.syson.sysml.util.TestUtils.assertContentEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;

import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;
import org.eclipse.syson.sysml.AttributeDefinition;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.LibraryPackage;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.VisibilityKind;
import org.eclipse.syson.sysml.util.ModelBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Test class for {@link TypeImpl}.
 *
 * @author Arthur Daussy
 */
public class TypeImplTest {

    @Test
    public void directionStopsAtTheFirstSupertypeThatProvidesIt() {
        var builder = new ModelBuilder();
        var owner = builder.create(PartDefinition.class);
        var feature = builder.createInWithName(AttributeUsage.class, owner, "value");
        feature.setDirection(FeatureDirectionKind.IN);
        var child = builder.create(PartDefinition.class);
        builder.addSubclassification(child, builder.create(PartDefinition.class));
        builder.addSubclassification(child, owner);
        builder.addSubclassification(child, new PartDefinitionImpl() {
            @Override
            public FeatureDirectionKind directionOfExcluding(Feature inheritedFeature, EList<Type> excluded) {
                return fail("The direction was already found in an earlier supertype");
            }
        });

        assertEquals(FeatureDirectionKind.IN, owner.directionOf(feature));
        assertEquals(FeatureDirectionKind.IN, child.directionOf(feature));
    }

    @Test
    public void directionSkipsExcludedTypesAndTerminatesOnCycles() {
        var builder = new ModelBuilder();
        var owner = builder.create(PartDefinition.class);
        var feature = builder.createInWithName(AttributeUsage.class, owner, "value");
        feature.setDirection(FeatureDirectionKind.INOUT);
        var child = builder.create(PartDefinition.class);
        var other = builder.create(PartDefinition.class);
        builder.addSubclassification(child, other);
        builder.addSubclassification(other, child);
        builder.addSubclassification(child, owner);

        assertEquals(FeatureDirectionKind.INOUT, child.directionOf(feature));
        EList<Type> excluded = new BasicEList<>(List.of(owner));
        assertNull(child.directionOfExcluding(feature, excluded));
        assertEquals(List.of(owner), excluded);
    }

    @Test
    public void directionReversesInheritedDirectionsOnAConjugatedType() {
        var builder = new ModelBuilder();
        var original = builder.create(PartDefinition.class);
        var input = builder.createInWithName(AttributeUsage.class, original, "input");
        input.setDirection(FeatureDirectionKind.IN);
        var output = builder.createInWithName(AttributeUsage.class, original, "output");
        output.setDirection(FeatureDirectionKind.OUT);
        var both = builder.createInWithName(AttributeUsage.class, original, "both");
        both.setDirection(FeatureDirectionKind.INOUT);
        var conjugated = builder.create(PartDefinition.class);
        var conjugation = builder.create(Conjugation.class);
        conjugation.setConjugatedType(conjugated);
        conjugation.setOriginalType(original);
        conjugated.getOwnedRelationship().add(conjugation);

        assertEquals(FeatureDirectionKind.OUT, conjugated.directionOf(input));
        assertEquals(FeatureDirectionKind.IN, conjugated.directionOf(output));
        assertEquals(FeatureDirectionKind.INOUT, conjugated.directionOf(both));
    }

    /**
     * Direct and transitive redefinitions inherit the original multiplicity without owning it.
     */
    @Test
    public void multiplicitiesThroughRedefinition() {
        var builder = new ModelBuilder();
        var root = builder.createRootNamespace();
        var base = builder.createInWithName(PartDefinition.class, root, "Base");
        var configured = builder.createInWithName(PartDefinition.class, root, "Configured");
        builder.addSubclassification(configured, base);
        var values = builder.createInWithName(AttributeUsage.class, base, "values");
        var multiplicity = builder.addIntMutiplicityRange(values, 2);
        var local = builder.createInWithName(AttributeUsage.class, configured, "values");
        builder.addRedefinition(local, values);
        var transitive = builder.create(AttributeUsage.class);
        builder.addRedefinition(transitive, local);

        assertNull(local.getMultiplicity());
        assertNull(transitive.getMultiplicity());
        assertContentEquals(local.multiplicities(), multiplicity);
        assertContentEquals(transitive.multiplicities(), multiplicity);
    }

    /**
     * An owned multiplicity takes precedence both locally and for further redefinitions.
     */
    @Test
    public void multiplicitiesStopAtOwnedMultiplicity() {
        var builder = new ModelBuilder();
        var base = builder.create(AttributeUsage.class);
        builder.addIntMutiplicityRange(base, 2);
        var intermediate = builder.create(AttributeUsage.class);
        builder.addRedefinition(intermediate, base);
        var multiplicity = builder.addIntMutiplicityRange(intermediate, 1);
        var local = builder.create(AttributeUsage.class);
        builder.addRedefinition(local, intermediate);

        assertContentEquals(intermediate.multiplicities(), multiplicity);
        assertContentEquals(local.multiplicities(), multiplicity);
        var localMultiplicity = builder.addIntMutiplicityRange(local, 3);
        assertContentEquals(local.multiplicities(), localMultiplicity);
    }

    /**
     * Diamonds deduplicate shared declarations and retain distinct declarations in encounter order.
     */
    @Test
    public void multiplicitiesThroughMultipleAndDiamondInheritance() {
        var builder = new ModelBuilder();
        var base = builder.create(AttributeUsage.class);
        var baseMultiplicity = builder.addIntMutiplicityRange(base, 2);
        var left = builder.create(AttributeUsage.class);
        builder.addRedefinition(left, base);
        var right = builder.create(AttributeUsage.class);
        builder.addRedefinition(right, base);
        var local = builder.create(AttributeUsage.class);
        builder.addRedefinition(local, left);
        builder.addRedefinition(local, right);

        assertContentEquals(local.multiplicities(), baseMultiplicity);
        var leftMultiplicity = builder.addIntMutiplicityRange(left, 2);
        assertEquals(List.of(leftMultiplicity, baseMultiplicity), local.multiplicities());
        var rightMultiplicity = builder.addIntMutiplicityRange(right, 2);
        assertEquals(List.of(leftMultiplicity, rightMultiplicity), local.multiplicities());
    }

    /**
     * A missing multiplicity or incomplete specialization produces an empty result.
     */
    @Test
    public void multiplicitiesWithoutDeclaration() {
        var builder = new ModelBuilder();
        var local = builder.create(AttributeUsage.class);
        assertContentEquals(local.multiplicities());

        var incomplete = builder.create(Specialization.class);
        incomplete.setSpecific(local);
        local.getOwnedRelationship().add(incomplete);
        assertContentEquals(local.multiplicities());

        var base = builder.create(AttributeUsage.class);
        builder.addRedefinition(local, base);
        assertContentEquals(local.multiplicities());
    }

    /**
     * Cycles terminate without hiding multiplicities reachable through another branch.
     */
    @Test
    public void multiplicitiesWithCycles() {
        var builder = new ModelBuilder();
        var local = builder.create(AttributeUsage.class);
        builder.addRedefinition(local, local);
        assertContentEquals(local.multiplicities());

        var other = builder.create(AttributeUsage.class);
        builder.addRedefinition(local, other);
        builder.addRedefinition(other, local);
        assertContentEquals(local.multiplicities());
        assertContentEquals(other.multiplicities());

        var base = builder.create(AttributeUsage.class);
        var multiplicity = builder.addIntMutiplicityRange(base, 2);
        builder.addRedefinition(other, base);
        assertContentEquals(local.multiplicities(), multiplicity);
        assertContentEquals(other.multiplicities(), multiplicity);
    }

    /**
     * Test model
     *
     * <pre>
     * namespace {
     * package p1 {
     *
     *       part def MegaDef {
     *       }
     *
     *       part def SuperSuperDef :> MegaDef{
     *          attribute attr0;
     *       }
     *
     *       part def SuperDerf :> SuperSuperDef{
     *           attribute attr1;
     *           private attribute privateAttr;
     *           protected attribute protectedAttr;
     *       }
     *
     *       part def SubDef :> SuperDerf;
     *
     *
     *   }
     * }
     * </pre>
     *
     * @author Arthur Daussy
     */
    private class TestModel {

        private final ModelBuilder builder = new ModelBuilder();

        private Namespace root;

        private Package p1;

        private AttributeDefinition attrDef1;

        private PartDefinition superDef;

        private AttributeUsage attr1;

        private AttributeUsage protectedAttr;

        private PartDefinition subDef;

        private AttributeUsage privateAttr;

        private PartDefinition superSuperDef;

        private AttributeUsage attr0;

        private PartDefinition megaDef;

        TestModel() {
            this.build();
        }

        public ModelBuilder getBuilder() {
            return this.builder;
        }

        private void build() {
            this.root = this.builder.createRootNamespace();

            this.p1 = this.builder.createInWithName(Package.class, this.root, "p1");

            this.attrDef1 = this.builder.createInWithName(AttributeDefinition.class, this.p1, "attrDef1");

            this.superDef = this.builder.createInWithName(PartDefinition.class, this.p1, "SuperDef");

            this.attr1 = this.builder.createInWithName(AttributeUsage.class, this.superDef, "attr1");
            this.builder.setType(this.attr1, this.attrDef1);
            this.privateAttr = this.builder.createInWithName(AttributeUsage.class, this.superDef, "privateAttr");
            this.privateAttr.getOwningFeatureMembership().setVisibility(VisibilityKind.PRIVATE);
            this.protectedAttr = this.builder.createInWithName(AttributeUsage.class, this.superDef, "protectedAttr");
            this.protectedAttr.getOwningFeatureMembership().setVisibility(VisibilityKind.PROTECTED);

            this.subDef = this.builder.createInWithName(PartDefinition.class, this.p1, "SubDef");

            this.superSuperDef = this.builder.createInWithName(PartDefinition.class, this.p1, "superSuperDef");
            this.attr0 = this.builder.createInWithName(AttributeUsage.class, this.superSuperDef, "attr0");

            this.megaDef = this.builder.createInWithName(PartDefinition.class, this.p1, "megaDef");

            this.builder.addSubclassification(this.subDef, this.superDef);
            this.builder.addSubclassification(this.superDef, this.superSuperDef);
            this.builder.addSubclassification(this.superSuperDef, this.megaDef);
        }
    }


    /**
     * Same-name owned features retain inherited homonyms until a semantic redefinition replaces them.
     */
    @DisplayName("Check that owned names do not hide inherited memberships without redefinition")
    @Test
    public void nameCollisionWithInheritedMemberships() {
        var testModel = new TestModel();

        assertContentEquals(testModel.subDef.visibleMemberships(new BasicEList<>(), false, false), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership());

        // A homonym introduces a validation conflict rather than a semantic replacement.
        AttributeUsage subDefAttr0 = testModel.getBuilder().createInWithName(AttributeUsage.class, testModel.subDef, "attr0");

        assertContentEquals(testModel.subDef.visibleMemberships(new BasicEList<>(), false, false),
                testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership(), subDefAttr0.getOwningMembership());
        assertContentEquals(testModel.subDef.getInheritedMembership(), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership(), testModel.protectedAttr.getOwningMembership());

        AttributeUsage subDefAttr1 = testModel.getBuilder().createInWithName(AttributeUsage.class, testModel.subDef, "attr1");
        assertContentEquals(testModel.subDef.visibleMemberships(new BasicEList<>(), false, false),
                subDefAttr1.getOwningMembership(), subDefAttr0.getOwningMembership(), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership());

        testModel.getBuilder().addRedefinition(subDefAttr0, testModel.attr0);
        testModel.getBuilder().addRedefinition(subDefAttr1, testModel.attr1);
        assertContentEquals(testModel.subDef.visibleMemberships(new BasicEList<>(), false, false), subDefAttr0.getOwningMembership(), subDefAttr1.getOwningMembership());

    }

    @DisplayName("Check that visible members of type get acces to inherited feature")
    @Test
    public void visibleMemberships() {
        var testModel = new TestModel();

        // Protected elements are not visible element
        assertContentEquals(testModel.subDef.visibleMemberships(new BasicEList<>(), false, false), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership());
        // No visible membership
        assertContentEquals(testModel.superDef.visibleMemberships(new BasicEList<>(), false, false), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership());
        assertContentEquals(testModel.superSuperDef.visibleMemberships(new BasicEList<>(), false, false), testModel.attr0.getOwningMembership());
        assertContentEquals(testModel.megaDef.visibleMemberships(new BasicEList<>(), false, false));

    }

    @DisplayName("Check that visible members with loop does not create an infinite loop when computing visibleMembership")
    @Test
    public void visibleMembershipsWithLoop() {
        var testModel = new TestModel();

        testModel.getBuilder().addSubclassification(testModel.megaDef, testModel.subDef);
        /**
         * <pre>
         * package p1 {
         *
         *       part def MegaDef :> SubDef{
         *       }
         *
         *       part def SuperSuperDef :> MegaDef{
         *          attribute attr0;
         *       }
         *
         *       part def SuperDerf :> SuperSuperDef{
         *           attribute attr1;
         *           private attribute privateAttr;
         *           protected attribute protectedAttr;
         *       }
         *
         *       part def SubDef :> SuperDerf;
         *
         *
         * }
         * </pre>
         **/

        assertContentEquals(testModel.megaDef.visibleMemberships(new BasicEList<>(), false, false), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership());
        assertContentEquals(testModel.subDef.visibleMemberships(new BasicEList<>(), false, false), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership());
        assertContentEquals(testModel.superDef.visibleMemberships(new BasicEList<>(), false, false), testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership());

    }

    @DisplayName("Check that visible members of type get access to inherited features")
    @Test
    public void inheritedMembers() {
        var testModel = new TestModel();

        assertContentEquals(testModel.subDef.inheritedMemberships(new BasicEList<>(), new BasicEList<>(), false),
                testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership(), testModel.protectedAttr.getOwningMembership());
        assertContentEquals(testModel.superDef.inheritedMemberships(new BasicEList<>(), new BasicEList<>(), false), testModel.attr0.getOwningMembership());
        assertContentEquals(testModel.superDef.getInheritedMembership(), testModel.attr0.getOwningMembership());
        assertContentEquals(testModel.superSuperDef.inheritedMemberships(new BasicEList<>(), new BasicEList<>(), false));
        assertContentEquals(testModel.megaDef.inheritedMemberships(new BasicEList<>(), new BasicEList<>(), false));

        // Inherited membership is a subset of membership.
        // All those elements should also be contained in memebership.

        assertContentEquals(testModel.subDef.getMembership(),
                testModel.attr1.getOwningMembership(), testModel.attr0.getOwningMembership(), testModel.protectedAttr.getOwningMembership());
        assertContentEquals(testModel.superDef.getMembership(),
                // All inherited from SuperSuperDef
                testModel.attr0.getOwningMembership(),
                // All contained in superDef
                testModel.attr1.getOwningMembership(), testModel.privateAttr.getOwningMembership(), testModel.protectedAttr.getOwningMembership());

        assertContentEquals(testModel.superSuperDef.getMembership(), testModel.attr0.getOwningMembership());
        assertContentEquals(testModel.megaDef.getMembership());

    }

    @DisplayName("Check that the features get access to inherited feature.")
    @Test
    public void getFeatures() {
        var testModel = new TestModel();

        assertContentEquals(testModel.subDef.getFeature(), testModel.attr1, testModel.attr0, testModel.protectedAttr);
        assertContentEquals(testModel.superDef.getFeature(), testModel.attr1, testModel.attr0, testModel.protectedAttr, testModel.privateAttr);
        assertContentEquals(testModel.superSuperDef.getFeature(), testModel.attr0);
        assertContentEquals(testModel.megaDef.getFeature());

    }

    @DisplayName("Check that allSupertypes do not stackoverflow.")
    @Test
    public void allSupertypes() {
        var testModel = new TestModel();

        assertContentEquals(testModel.subDef.allSupertypes(), testModel.subDef, testModel.superDef, testModel.superSuperDef, testModel.megaDef);
        assertContentEquals(testModel.superDef.allSupertypes(), testModel.superDef, testModel.superSuperDef, testModel.megaDef);
        assertContentEquals(testModel.superSuperDef.allSupertypes(), testModel.superSuperDef, testModel.megaDef);
        assertContentEquals(testModel.megaDef.allSupertypes(), testModel.megaDef);

        testModel.getBuilder().addSubclassification(testModel.megaDef, testModel.subDef);
        /**
         * <pre>
         * package p1 {
         *
         *       part def MegaDef :> SubDef{
         *       }
         *
         *       part def SuperSuperDef :> MegaDef{
         *          attribute attr0;
         *       }
         *
         *       part def SuperDerf :> SuperSuperDef{
         *           attribute attr1;
         *           private attribute privateAttr;
         *           protected attribute protectedAttr;
         *       }
         *
         *       part def SubDef :> SuperDerf;
         *
         *
         * }
         * </pre>
         **/
        assertContentEquals(testModel.subDef.allSupertypes(), testModel.subDef, testModel.superDef, testModel.superSuperDef, testModel.megaDef);
        assertContentEquals(testModel.superDef.allSupertypes(), testModel.subDef, testModel.superDef, testModel.superSuperDef, testModel.megaDef);
        assertContentEquals(testModel.superSuperDef.allSupertypes(), testModel.subDef, testModel.superDef, testModel.superSuperDef, testModel.megaDef);
        assertContentEquals(testModel.megaDef.allSupertypes(), testModel.subDef, testModel.superDef, testModel.superSuperDef, testModel.megaDef);

    }

    @DisplayName("Check specializesFromLibrary")
    @Test
    public void specializesFromLibrary() {
        var testModel = new TestModel();
        var library = testModel.getBuilder().createRootNamespace();
        var libraryPackage = testModel.getBuilder().createInWithName(LibraryPackage.class, library, "MyLibrary");
        var baseAttribute = testModel.getBuilder().createInWithName(AttributeUsage.class, libraryPackage, "baseAttribute");

        testModel.getBuilder().addSubsetting(testModel.attr0, baseAttribute);

        /**
         * <pre>
         * package p1 {
         *       part def SuperSuperDef :> MegaDef{
         *          attribute attr0 :> baseAttribute;
         *       }
         * }
         * libraryPackage MyLibrary {
         *       attribute baseAttribute;
         * }
         * </pre>
         **/

        assertTrue(testModel.attr0.specializesFromLibrary("MyLibrary::baseAttribute"));
    }
}
