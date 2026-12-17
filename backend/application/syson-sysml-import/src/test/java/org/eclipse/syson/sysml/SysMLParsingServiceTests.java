/*******************************************************************************
 * Copyright (c) 2026 Obeo.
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
package org.eclipse.syson.sysml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.application.configuration.SysONDefaultLibrariesConfiguration;
import org.eclipse.syson.application.configuration.SysONLoadDefaultLibrariesOnApplicationStartConfiguration;
import org.eclipse.syson.sysml.dto.ExpressionPropertiesInput;
import org.eclipse.syson.sysml.dto.FeatureValueExpressionPropertiesInput;
import org.eclipse.syson.sysml.metamodel.services.textual.SysONTextSerializer;
import org.eclipse.syson.sysml.services.SysMLExpressionEditor;
import org.eclipse.syson.sysml.services.SysMLMetamodelCopier;
import org.eclipse.syson.sysml.services.SysMLParsingResult;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.omg.sysml.lang.sysml.SysMLPackage;

/**
 * Exercises metamodel conversion, contextual resolution, and isolated import failures without Node.
 *
 * @author arichard
 */
public class SysMLParsingServiceTests {

    private final SysMLParsingService parsingService = new SysMLParsingService();

    /**
     * Persisted classifier and feature names must remain compatible as either generated metamodel evolves.
     */
    @DisplayName("GIVEN both SysML metamodels, WHEN comparing persisted features, THEN classifier names, feature types, and enum literals are compatible")
    @Test
    public void verifiesPersistedMetamodelCompatibility() {
        assertThat(SysmlPackage.eINSTANCE.getEClassifiers()).extracting(classifier -> classifier.getName())
                .containsExactlyInAnyOrderElementsOf(SysMLPackage.eINSTANCE.getEClassifiers().stream().map(classifier -> classifier.getName()).toList());
        for (var classifier : SysmlPackage.eINSTANCE.getEClassifiers()) {
            var target = SysMLPackage.eINSTANCE.getEClassifier(classifier.getName());
            if (classifier instanceof EClass sourceClass) {
                assertThat(target).isInstanceOf(EClass.class);
                for (var feature : sourceClass.getEAllStructuralFeatures()) {
                    if (!feature.isDerived() && !feature.isTransient() && feature != EcorePackage.Literals.EMODEL_ELEMENT__EANNOTATIONS) {
                        var targetFeature = ((EClass) target).getEStructuralFeature(feature.getName());
                        assertThat(targetFeature).as(sourceClass.getName() + "." + feature.getName()).isNotNull();
                        assertThat(targetFeature.getEType().getName()).isEqualTo(feature.getEType().getName());
                        assertThat(targetFeature.isMany()).isEqualTo(feature.isMany());
                    }
                }
            } else if (classifier instanceof EEnum sourceEnum) {
                assertThat(target).isInstanceOf(EEnum.class);
                assertThat(((EEnum) target).getELiterals()).extracting(literal -> literal.getLiteral())
                        .containsExactlyInAnyOrderElementsOf(sourceEnum.getELiterals().stream().map(literal -> literal.getLiteral()).toList());
            }
        }
    }

    /**
     * Existing package and type references must resolve to the actual SysON objects, including after serialization.
     */
    @DisplayName("GIVEN an existing annotated package, WHEN importing and reloading a reference to it, THEN original object identities and annotations are preserved")
    @Test
    public void resolvesExistingPackageWithoutCopyingItBack() throws Exception {
        ResourceSet context = this.context();
        Namespace existing = (Namespace) context.getResources().getFirst().getContents().getFirst();
        Package p = SysmlFactory.eINSTANCE.createPackage();
        p.setDeclaredName("P");
        this.own(existing, p);
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("T");
        this.own(p, definition);
        var annotation = EcoreFactory.eINSTANCE.createEAnnotation();
        annotation.setSource("test.annotation");
        p.getEAnnotations().add(annotation);
        String originalId = definition.getElementId();

        var result = this.parse(context, null, "package Q { import P::*; part t : T; }");

        assertThat(result.messages()).isEmpty();
        assertThat(this.all(result.root(), NamespaceImport.class)).singleElement().satisfies(imp -> assertThat(imp.getImportedNamespace()).isSameAs(p));
        assertThat(this.all(result.root(), FeatureTyping.class)).singleElement().satisfies(typing -> assertThat(typing.getType()).isSameAs(definition));
        assertThat(p.getOwnedMember()).containsExactly(definition);
        assertThat(p.getEAnnotations()).containsExactly(annotation);
        assertThat(definition.getElementId()).isEqualTo(originalId);
        assertThat(context.getResources()).hasSize(1);

        Resource imported = new XMIResourceImpl(URI.createURI("memory:/imported.xmi"));
        context.getResources().add(imported);
        imported.getContents().add(result.root());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        imported.save(bytes, Map.of());
        context.getResources().remove(imported);
        Resource reloaded = new XMIResourceImpl(imported.getURI());
        context.getResources().add(reloaded);
        reloaded.load(new ByteArrayInputStream(bytes.toByteArray()), Map.of());
        assertThat(this.all(reloaded.getContents().getFirst(), FeatureTyping.class)).singleElement()
                .satisfies(typing -> assertThat(typing.getType()).isSameAs(definition));
    }

    /**
     * The insertion parent must participate in name resolution before any content is committed.
     */
    @DisplayName("GIVEN a contextual type, WHEN inserting a fragment without a semicolon, THEN its local members resolve without modifying the parent")
    @Test
    public void resolvesMembersOfTheInsertionParent() {
        ResourceSet context = this.context();
        Namespace root = (Namespace) context.getResources().getFirst().getContents().getFirst();
        PartDefinition parent = SysmlFactory.eINSTANCE.createPartDefinition();
        parent.setDeclaredName("Parent");
        this.own(root, parent);
        PartDefinition localType = SysmlFactory.eINSTANCE.createPartDefinition();
        localType.setDeclaredName("Local");
        this.own(parent, localType);

        var result = this.parse(context, parent, "part child : Local");

        assertThat(result.messages()).isEmpty();
        assertThat(this.all(result.root(), FeatureTyping.class)).singleElement().satisfies(typing -> assertThat(typing.getType()).isSameAs(localType));
        assertThat(result.root().getOwnedRelationship()).singleElement().isInstanceOf(FeatureMembership.class);
        assertThat(parent.getOwnedMember()).containsExactly(localType);
    }

    /**
     * Contextual fragments must see inherited members, aliases, and imports from the original parent.
     */
    @DisplayName("GIVEN a parent with inheritance, aliases, and imports, WHEN inserting text, THEN references resolve to original context members")
    @Test
    public void resolvesInheritedAndImportedContextMembers() {
        ResourceSet context = this.context();
        var initial = this.parse(context, null, """
                package Existing {
                    part def Base { part sibling; }
                    package More { part def Other; }
                    part def Parent :> Base {
                        part def Local;
                        alias Alias for Local;
                        import More::*;
                    }
                }
                """);
        assertThat(initial.messages()).isEmpty();
        context.getResources().getFirst().getContents().clear();
        context.getResources().getFirst().getContents().add(initial.root());
        PartDefinition parent = this.all(initial.root(), PartDefinition.class).stream().filter(type -> "Parent".equals(type.getDeclaredName())).findFirst().orElseThrow();
        var result = this.parse(context, parent, "part a : Alias; part b : Other; part c subsets sibling;");

        assertThat(result.messages()).isEmpty();
        assertThat(this.all(result.root(), FeatureTyping.class)).extracting(FeatureTyping::getType)
                .hasSize(2).allSatisfy(type -> assertThat(type.eResource()).isSameAs(parent.eResource()));
        assertThat(this.all(result.root(), Subsetting.class)).singleElement()
                .satisfies(subsetting -> assertThat(subsetting.getSubsettedFeature()).isSameAs(this.all(initial.root(), PartUsage.class).getFirst()));
    }

    /**
     * Different enum ordinals/defaults and unset attributes must survive the metamodel boundary.
     */
    @DisplayName("GIVEN enum defaults and unset attributes, WHEN copying between metamodels, THEN literal values and unset states are preserved")
    @Test
    public void preservesEnumLiteralsAndUnsetAttributes() {
        var forward = new SysMLMetamodelCopier(SysmlPackage.eINSTANCE, SysMLPackage.eINSTANCE, Map.of());
        StateSubactionMembership membership = SysmlFactory.eINSTANCE.createStateSubactionMembership();
        var mirrored = (org.omg.sysml.lang.sysml.StateSubactionMembership) forward.copy(membership);
        assertThat(mirrored.getKind().getLiteral()).isEqualTo(membership.getKind().getLiteral());

        PartUsage usage = SysmlFactory.eINSTANCE.createPartUsage();
        var backward = new SysMLMetamodelCopier(SysMLPackage.eINSTANCE, SysmlPackage.eINSTANCE, Map.of());
        PartUsage copy = (PartUsage) backward.copy(forward.copy(usage));
        assertThat(copy.isSetDirection()).isFalse();
        assertThat(copy.isSetPortionKind()).isFalse();
        usage.setDirection(FeatureDirectionKind.INOUT);
        usage.setPortionKind(PortionKind.TIMESLICE);
        copy = (PartUsage) backward.copy(forward.copy(usage));
        assertThat(copy.isSetDirection()).isTrue();
        assertThat(copy.getDirection()).isEqualTo(FeatureDirectionKind.INOUT);
        assertThat(copy.isSetPortionKind()).isTrue();
        assertThat(copy.getPortionKind()).isEqualTo(PortionKind.TIMESLICE);
    }

    /**
     * Recovery must retain usable content and report unsupported or unparsed source instead of silently ignoring it.
     */
    @DisplayName("GIVEN invalid SysML input, WHEN importing text, THEN recoverable content and diagnostics are returned without dangling references")
    @Test
    public void reportsSyntaxAndUnresolvedNames() {
        var unresolved = this.parse(this.context(), null, "package P { part p : Missing; }");
        assertThat(unresolved.root()).isNotNull();
        assertThat(unresolved.messages()).anySatisfy(message -> {
            assertThat(message.body()).contains("Missing");
            assertThat(message.level()).isEqualTo(MessageLevel.WARNING);
        });
        assertThat(this.all(unresolved.root(), FeatureTyping.class)).singleElement().satisfies(typing -> assertThat(typing.getType()).isNull());
        var unsupported = this.parse(this.context(), null, "package P; class C;");
        assertThat(unsupported.messages()).anySatisfy(message -> {
            assertThat(message.body()).contains("line 1:");
            assertThat(message.level()).isEqualTo(MessageLevel.ERROR);
        });
        var malformed = this.parse(this.context(), null, "package P { part a; @@@ }");
        assertThat(malformed.messages()).anyMatch(message -> message.level() == MessageLevel.ERROR);
        var recovered = this.parse(this.context(), null, "package Recovered { part a;; part b; }");
        assertThat(recovered.messages()).anyMatch(message -> message.level() == MessageLevel.ERROR);
        assertThat(recovered.root()).isNotNull();
        assertThat(this.all(recovered.root(), PartUsage.class)).extracting(PartUsage::getDeclaredName).containsExactly("a", "b");
    }

    /**
     * Repeated dependency clients have distinct warning locations when unresolved and one model reference when resolved.
     */
    @Test
    public void reportsEachUnresolvedClientOccurrence() {
        var result = this.parse(new ResourceSetImpl(), null, """
                package P {
                    part p;
                    dependency from Missing, p,
                        Missing, p to p;
                }
                """);

        assertThat(result.messages()).satisfiesExactly(
                first -> {
                    assertThat(first.body()).startsWith("line 3:20-3:27: Unable to resolve name 'Missing' for reference 'client'");
                    assertThat(first.level()).isEqualTo(MessageLevel.WARNING);
                },
                second -> {
                    assertThat(second.body()).startsWith("line 4:8-4:15: Unable to resolve name 'Missing' for reference 'client'");
                    assertThat(second.level()).isEqualTo(MessageLevel.WARNING);
                });
        assertThat(this.all(result.root(), Dependency.class)).singleElement().satisfies(dependency ->
                assertThat(dependency.getClient()).extracting(Element::getDeclaredName).containsExactly("p"));
    }

    /**
     * A target succession following explicit successions is invalid and must not be silently accepted.
     */
    @DisplayName("GIVEN a misplaced then after explicit successions, WHEN importing an action, THEN recovery reports a syntax diagnostic")
    @Test
    public void reportsMisplacedJoinTargetSuccession() {
        var result = this.parse(this.context(), null, "action A { join j; first start then j; then done; }");

        assertThat(result.root()).isNotNull();
        assertThat(result.messages()).anySatisfy(message -> {
            assertThat(message.body()).contains("line 1:", "then");
            assertThat(message.level()).isEqualTo(MessageLevel.ERROR);
        });
    }

    @DisplayName("GIVEN a then succession without a semicolon, WHEN importing an action definition, THEN the succession target still resolves")
    @Test
    public void resolvesSuccessionTargetAfterMissingSemicolon() {
        var result = this.parse(this.context(), null, """
                package P {
                  action def A {
                    action x;
                    then x
                    action z;
                  }
                }
                """);

        assertThat(result.messages()).singleElement().satisfies(message -> {
            assertThat(message.body()).contains("line 4:10: expecting {';', '{'}");
            assertThat(message.level()).isEqualTo(MessageLevel.ERROR);
        });
        var definition = this.all(result.root(), ActionDefinition.class).getFirst();
        var target = this.all(definition, ActionUsage.class).stream().filter(action -> "x".equals(action.getDeclaredName())).findFirst().orElseThrow();
        assertThat(this.all(definition, SuccessionAsUsage.class)).singleElement().satisfies(succession -> {
            var ends = succession.getOwnedRelationship().stream().filter(EndFeatureMembership.class::isInstance).toList();
            assertThat(ends).hasSize(2);
            assertThat(this.all(ends.getLast(), ReferenceSubsetting.class)).singleElement()
                    .satisfies(subsetting -> assertThat(subsetting.getReferencedFeature()).isSameAs(target));
        });
    }

    /**
     * Exported transition names must reparse to the same original standard-library targets.
     */
    @DisplayName("GIVEN a transition using this and done, WHEN importing, exporting, and reimporting, THEN the original library targets are preserved")
    @Test
    public void preservesTransitionLibraryTargetsAcrossTextualRoundTrip() {
        ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        var imported = this.parse(context, null, """
                package P {
                    attribute def Sig;
                    part p;
                    state def S {
                        state S1;
                        transition S1 accept s : Sig do send s via this to p then done;
                    }
                }
                """);
        assertThat(imported.messages()).isEmpty();
        var resource = new XMIResourceImpl(URI.createURI("memory:/roundtrip.xmi"));
        context.getResources().add(resource);
        resource.getContents().add(imported.root());
        String text = new SysONTextSerializer().serialize(imported.root());
        assertThat(text).contains("then done;");

        var reimported = this.parse(context, null, text);

        assertThat(reimported.messages()).isEmpty();
        var originalThis = this.all(imported.root(), Membership.class).stream().map(Membership::getMemberElement)
                .filter(element -> element != null && "this".equals(element.getName())).findFirst().orElseThrow();
        assertThat(originalThis.getQualifiedName()).isEqualTo("Actions::Action::subactions::this");
        assertThat(this.all(reimported.root(), Membership.class)).anySatisfy(membership -> assertThat(membership.getMemberElement()).isSameAs(originalThis));
        var originalDone = this.all(imported.root(), ReferenceSubsetting.class).stream().map(ReferenceSubsetting::getReferencedFeature)
                .filter(element -> element != null && "done".equals(element.getName())).findFirst().orElseThrow();
        assertThat(originalDone.getQualifiedName()).isEqualTo("States::StateAction::done");
        assertThat(this.all(reimported.root(), ReferenceSubsetting.class)).anySatisfy(subsetting -> assertThat(subsetting.getReferencedFeature()).isSameAs(originalDone));
    }

    /**
     * Naming a reference looks names up through cyclic imports: a lookup that cuts a cycle short misses what the
     * lookup it cycles back to finds, and must not serve the next references. {@code B} sees {@code Lib::X} through
     * {@code A}, so in {@code Second} a bare {@code X} is ambiguous, whichever package is named first.
     */
    @DisplayName("GIVEN packages importing each other, WHEN exporting the model loaded from a project, THEN each specialization keeps its target, in any package order")
    @Test
    public void keepsTargetsThroughCyclicImports() throws IOException {
        String first = """
                package First {
                    private import A::*;
                    part def UseLib :> Lib::X;
                }
                """;
        String second = """
                package Second {
                    private import B::*;
                    private import Fallback::*;
                    part def UseFallback :> Fallback::X;
                }
                """;
        for (String packages : List.of(first + second, second + first)) {
            ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
            var imported = this.parse(context, null, """
                    package Lib { part def X; }
                    package Fallback { part def X; }
                    package A { public import B::*; public import Lib::*; }
                    package B { public import A::*; }
                    """ + packages);
            assertThat(imported.messages()).isEmpty();

            String text = this.assertExportKeepsReferenceTargets(this.reload(context, imported.root(), "Cycle"));

            assertThat(text).contains("part def UseLib :> X;", "part def UseFallback :> Fallback::X;");
        }
    }

    /**
     * The linker does not resolve the target of an alias through the alias itself: {@code alias Torque for Torque;}
     * names nothing, and the specializations through the alias lose their target.
     */
    @DisplayName("GIVEN an alias named like its target, WHEN exporting the model loaded from a project, THEN the alias names its target without itself")
    @Test
    public void namesTheTargetOfAnAliasWithoutTheAlias() throws IOException {
        ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        var imported = this.parse(context, null, """
                package Lib {
                    part def Torque;
                }
                package Client {
                    alias Torque for Lib::Torque;
                    part def Use :> Torque;
                }
                """);
        assertThat(imported.messages()).isEmpty();

        String text = this.assertExportKeepsReferenceTargets(this.reload(context, imported.root(), "Alias"));

        assertThat(text).contains("alias Torque for Lib::Torque;", "part def Use :> Torque;");
    }

    /**
     * An import of a package in another document brings its members, although the export reads the model without
     * resolving the proxies of the references to that document: seen through an unresolved proxy, {@code Lib} would
     * bring nothing, and a bare {@code X} would seem to designate {@code Fallback::X} only.
     */
    @DisplayName("GIVEN an import of a package in another document, WHEN exporting the model loaded from a project, THEN names account for the members of that package")
    @Test
    public void accountsForTheMembersImportedFromAnotherDocument() throws IOException {
        ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        this.addDocument(context, "Lib", """
                package Lib {
                    part def X;
                }
                """);
        var client = this.parse(context, null, """
                package Fallback {
                    part def X;
                }
                package Client {
                    private import Lib::*;
                    private import Fallback::*;
                    part def Use :> Fallback::X;
                }
                """);
        assertThat(client.messages()).isEmpty();

        String text = this.assertExportKeepsReferenceTargets(this.reload(context, client.root(), "Client"));

        assertThat(text).contains("part def Use :> Fallback::X;");
    }

    /**
     * A model reloaded from a project no longer has the wording recorded at import: its export must still name every
     * reference so that it reimports without diagnostics, as the textual editor reparses it on save.
     */
    @DisplayName("GIVEN references through unnamed perform actions, verified requirement chains and message ends, WHEN exporting the model without its import wording and reimporting it, THEN every name resolves")
    @Test
    public void reimportsTheExportOfAReloadedModel() throws Exception {
        ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        var imported = this.parse(context, null, """
                package FixesDemo {
                    private import ISQ::*;
                    item def SensedSpeed;
                    package Requirements {
                        requirement def MassRequirement {
                            attribute massActual :> ISQ::mass;
                        }
                        ref requirement vehicleSpecification {
                            requirement <'1'> vehicleMassRequirement : MassRequirement {
                                attribute redefines massActual;
                            }
                        }
                    }
                    package VerificationCases {
                        public import Requirements::*;
                        action def WeighVehicle {
                            out massMeasured :> ISQ::mass;
                        }
                        ref verification massTests {
                            objective {
                                verify vehicleSpecification.vehicleMassRequirement {
                                    redefines massActual = weighVehicle.massMeasured;
                                }
                            }
                            action weighVehicle : WeighVehicle;
                        }
                    }
                    package VerificationSystem {
                        public import VerificationCases::*;
                        ref part verificationContext {
                            perform massTests;
                            part scale {
                                perform massTests.weighVehicle;
                            }
                        }
                    }
                    occurrence def CruiseScenario {
                        part speedSensor {
                            event sendSensedSpeed.sourceEvent;
                        }
                        part cruiseController {
                            event sendSensedSpeed.targetEvent;
                        }
                        message sendSensedSpeed of SensedSpeed;
                    }
                }
                """);
        assertThat(imported.messages()).isEmpty();

        String text = this.assertExportKeepsReferenceTargets(this.reload(context, imported.root(), "reloaded"));

        assertThat(text).contains("perform massTests.weighVehicle;", "massActual = weighVehicle.massMeasured;", "event sendSensedSpeed.sourceEvent;",
                "event sendSensedSpeed.targetEvent;");
    }

    /**
     * A segment after a dot names a member of the feature before it: {@code nested::val} in {@code a.nested::val}
     * names the {@code val} of {@code nested}, while {@code a.val} would name the {@code val} of the type of
     * {@code a}, and reparse without diagnostics. The target of the segment is a proxy when the library is another
     * document, and loaded when it is in the same document: both are named from the feature before them.
     */
    @DisplayName("GIVEN feature chain segments named by a path from the feature before them, WHEN exporting the model loaded from a project, THEN the paths designate the same features")
    @ParameterizedTest(name = "library in the same document: {0}")
    @ValueSource(booleans = { false, true })
    public void keepsTheTargetOfAQualifiedChainSegmentInAReloadedModel(boolean sameDocument) throws IOException {
        ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        String library = """
                package Lib {
                    part def A {
                        part nested {
                            attribute val {
                                attribute x;
                            }
                        }
                        attribute val {
                            attribute x;
                        }
                    }
                    part def B {
                        part inner : A;
                    }
                }
                """;
        String client = """
                package Client {
                    part a : Lib::A;
                    part b : Lib::B;
                    attribute result :> a.nested::val;
                    attribute deep :> b.inner.nested::val;
                    attribute byValue = a.nested::val;
                    attribute deepByValue = b.inner.nested::val;
                    attribute appended = a.nested::val.x;
                }
                """;
        String text = client;
        if (sameDocument) {
            text = library + client;
        } else {
            this.addDocument(context, "Lib", library);
        }
        var parsed = this.parse(context, null, text);
        assertThat(parsed.messages()).isEmpty();

        String exported = this.assertExportKeepsReferenceTargets(this.reload(context, parsed.root(), "Client"));

        assertThat(exported).contains("attribute result :> a.nested::val;", "attribute deep :> b.inner.nested::val;", "attribute byValue = a.nested::val;",
                "attribute deepByValue = b.inner.nested::val;", "attribute appended = a.nested::val.x;");
    }

    /**
     * A name found in an enclosing scope is only valid where nothing closer shadows it: {@code torque} names the
     * imported {@code ISQ::torque} in {@code MotorInput}, but in {@code MotorOutput} it names the feature declaring the
     * reference. Naming the first reference must not decide how the second one is named.
     */
    @DisplayName("GIVEN a name that a nested feature shadows, WHEN exporting the model loaded from a project, THEN it is not used where it is shadowed")
    @Test
    public void doesNotReuseANameWhereItIsShadowed() throws IOException {
        ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        var parsed = this.parse(context, null, """
                package EV {
                    private import SI::*;
                    private import StateSpaceRepresentation::*;
                    part def Motor {
                        attribute def MotorInput :> Input {
                            attribute friction :> ISQ::torque;
                        }
                        attribute def MotorOutput :> Output {
                            attribute torque :> ISQ::torque;
                        }
                    }
                }
                """);
        assertThat(parsed.messages()).isEmpty();

        String text = this.assertExportKeepsReferenceTargets(this.reload(context, parsed.root(), "EV"));

        assertThat(text).doesNotContain("torque :> torque;");
    }

    /**
     * A redefined feature is looked up in the supertypes of the type owning the redefinition, which are proxies once a
     * model is loaded from a project when they come from a library: {@code transformation} is a member of the type of
     * the redefined {@code coordinateFrame}, and must not be written through the redefining anonymous feature, whose
     * name is {@code coordinateFrame} too.
     */
    @DisplayName("GIVEN a feature redefined from a library supertype, WHEN exporting the model loaded from a project, THEN its name is looked up in that supertype")
    @Test
    public void namesARedefinedFeatureFromALoadedLibrarySupertype() throws IOException {
        ResourceSet context = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        var parsed = this.parse(context, null, """
                package Geometry {
                    private import SpatialItems::*;
                    part def Chassis :> SpatialItem;
                    part vehicle : SpatialItem {
                        part chassis : Chassis [1] :> componentParts {
                            attribute :>> coordinateFrame {
                                attribute :>> transformation;
                            }
                        }
                    }
                }
                """);
        assertThat(parsed.messages()).isEmpty();

        String text = this.assertExportKeepsReferenceTargets(this.reload(context, parsed.root(), "Geometry"));

        assertThat(text).contains("attribute :>> transformation;");
    }

    /**
     * Bare imports need a default visibility without modifying explicit modifiers or text inside comments and strings.
     */
    @Test
    @DisplayName("GIVEN bare and explicit imports, WHEN importing text, THEN bare visibility is public and explicit visibility is preserved")
    public void suppliesDefaultImportVisibility() {
        var result = this.parse(this.context(), null, """
                package P { part def T; }
                package Q { part def U; }
                package R { part def V; }
                package Uses {
                    /* import is documentation */
                    import P::*;
                    private import Q::*;
                    protected import R::*;
                    public import P::T;
                    attribute label = "import P::*;";
                }
                """);

        assertThat(result.messages()).isEmpty();
        assertThat(this.all(result.root(), NamespaceImport.class)).extracting(NamespaceImport::getVisibility)
                .containsExactly(VisibilityKind.PUBLIC, VisibilityKind.PRIVATE, VisibilityKind.PROTECTED);
        assertThat(this.all(result.root(), MembershipImport.class)).singleElement()
                .satisfies(membership -> assertThat(membership.getVisibility()).isEqualTo(VisibilityKind.PUBLIC));
        assertThat(this.all(result.root(), LiteralString.class)).singleElement()
                .satisfies(literal -> assertThat(literal.getValue()).isEqualTo("import P::*;"));
    }

    /**
     * Synthetic visibility tokens must not shift diagnostics or permit silently ignored source after the root.
     */
    @Test
    @DisplayName("GIVEN bare imports followed by unsupported syntax, WHEN importing text, THEN trailing input is reported at its original location")
    public void reportsTrailingInputAtOriginalLocation() {
        var result = this.parse(this.context(), null, "import Missing::*;\nimport Other::*;\n}");

        assertThat(result.messages()).anySatisfy(message -> {
            assertThat(message.body()).contains("line 3:0: extraneous input '}' expecting");
            assertThat(message.level()).isEqualTo(MessageLevel.ERROR);
        });
    }

    @Test
    @DisplayName("A draft with a recoverable syntax error is refused before resolving its references")
    public void skipsLinkingForMalformedDrafts() {
        var context = this.context();
        String text = "part p : Missing;\n}";
        var input = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));

        var draft = this.parsingService.parseDocumentDraft(context, input);
        var imported = this.parse(context, null, text);

        assertThat(draft.root()).isNull();
        assertThat(draft.messages()).singleElement().satisfies(message -> assertThat(message.body()).startsWith("line 2:"));
        assertThat(imported.root()).isNotNull();
        assertThat(imported.messages()).anyMatch(message -> message.body().contains("Unable to resolve name 'Missing'"));
    }

    /**
     * A draft with a name that resolves to the wrong metaclass reports the full target range.
     */
    @Test
    public void reportsRejectedTypingInDraft() {
        String text = "package P { package Wrong {} part x : Wrong; }";
        var draft = this.parsingService.parseDocumentDraft(this.context(), new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));

        assertThat(draft.messages()).singleElement().satisfies(message -> {
            assertThat(message.body()).startsWith("line 1:38-1:43: ").contains("Wrong (type Package) can't be assigned");
            assertThat(message.level()).isEqualTo(MessageLevel.ERROR);
        });
        assertThat(this.all(draft.root(), FeatureTyping.class)).singleElement().satisfies(typing -> assertThat(typing.getType()).isNull());
    }

    /**
     * Retrying a library name reports earlier rejected assignments alongside names that remain missing.
     */
    @Test
    public void reportsRejectedAndMissingTargetsAfterDraftRetry() {
        var context = this.context();
        this.addDocument(context, "SI", "library package SI { part def Available; }");
        String text = """
                package P {
                    package Wrong {}
                    part x : Wrong;
                    part y : Missing;
                    part z : Available;
                }
                """;
        var draft = this.parsingService.parseDocumentDraft(context, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));

        assertThat(draft.messages()).satisfiesExactly(
                rejected -> {
                    assertThat(rejected.body()).startsWith("line 3:13-3:18: ").contains("Wrong (type Package) can't be assigned");
                    assertThat(rejected.level()).isEqualTo(MessageLevel.ERROR);
                },
                missing -> {
                    assertThat(missing.body()).startsWith("line 4:13-4:20: Unable to resolve name 'Missing'");
                    assertThat(missing.level()).isEqualTo(MessageLevel.WARNING);
                });
        assertThat(this.all(draft.root(), FeatureTyping.class)).extracting(FeatureTyping::getType).filteredOn(type -> type != null)
                .singleElement().satisfies(type -> assertThat(type.getDeclaredName()).isEqualTo("Available"));
    }

    /**
     * A producer of SysML text can check that the text reads back without paying for its linking.
     */
    @Test
    @DisplayName("GIVEN a text, WHEN checking its syntax, THEN only its syntax errors are reported, at their location")
    public void checksSyntaxWithoutLinking() {
        assertThat(this.parsingService.checkSyntax("package P { part p : Missing; }")).isEmpty();
        assertThat(this.parsingService.checkSyntax("package P {\n    private import ;\n}"))
                .anySatisfy(message -> assertThat(message.body()).startsWith("line 2:"));
    }

    /**
     * Concurrent workspaces must never resolve names against another project's copy.
     */
    @DisplayName("GIVEN concurrent editing contexts, WHEN importing identical names, THEN each reference targets its own project")
    @Test
    public void keepsConcurrentProjectsIsolated() {
        List<CompletableFuture<SysMLParsingResult>> results = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            ResourceSet context = this.context();
            Namespace root = (Namespace) context.getResources().getFirst().getContents().getFirst();
            PartDefinition type = SysmlFactory.eINSTANCE.createPartDefinition();
            type.setDeclaredName("Local");
            this.own(root, type);
            results.add(CompletableFuture.supplyAsync(() -> {
                var result = this.parse(context, null, "part p : Local;");
                assertThat(result.messages()).isEmpty();
                assertThat(this.all(result.root(), FeatureTyping.class)).singleElement().satisfies(typing -> assertThat(typing.getType()).isSameAs(type));
                return result;
            }));
        }
        results.forEach(CompletableFuture::join);
    }

    /**
     * A draft replaces its document: it is linked against the other documents of the project, which may still
     * reference the document it replaces.
     */
    @DisplayName("GIVEN a document used by another document, WHEN parsing a draft of it against the other document alone, THEN the draft links against the other document")
    @Test
    public void parsesTheDraftOfADocumentUsedByAnotherDocument() {
        ResourceSet context = this.context();
        Resource definitions = context.getResources().getFirst();
        var parsedDefinitions = this.parse(context, null, "package Definitions { part def Engine; }");
        assertThat(parsedDefinitions.messages()).isEmpty();
        definitions.getContents().set(0, parsedDefinitions.root());
        Resource architecture = new XMIResourceImpl(URI.createURI("memory:/architecture.xmi"));
        context.getResources().add(architecture);
        var parsedArchitecture = this.parse(context, null, "package Architecture { private import Definitions::*; part engine : Engine; }");
        assertThat(parsedArchitecture.messages()).isEmpty();
        architecture.getContents().add(parsedArchitecture.root());
        PartUsage engine = this.all(architecture.getContents().getFirst(), PartUsage.class).getFirst();
        ResourceSet otherDocuments = new ResourceSetImpl();
        otherDocuments.getResources().add(architecture);

        var draft = this.parse(otherDocuments, null, "package Definitions { part def Engine; part def Car { part motor :> Architecture::engine; } }");

        assertThat(draft.messages()).isEmpty();
        assertThat(this.all(draft.root(), Subsetting.class)).singleElement().satisfies(subsetting -> assertThat(subsetting.getSubsettedFeature()).isSameAs(engine));
        assertThat(this.all(architecture.getContents().getFirst(), FeatureTyping.class)).singleElement()
                .satisfies(typing -> assertThat(typing.getType().eResource()).isSameAs(definitions));
    }

    /**
     * Invalid expression edits must not create ownerships or modify existing values and feature-value properties.
     */
    @DisplayName("GIVEN an existing expression and properties, WHEN an edit cannot resolve a name, THEN containment, expression, and properties remain unchanged")
    @Test
    public void leavesFailedExpressionEditsUntouched() {
        ResourceSet context = this.context();
        Namespace root = (Namespace) context.getResources().getFirst().getContents().getFirst();
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.own(root, attribute);
        FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
        value.setIsDefault(true);
        value.setIsInitial(true);
        LiteralInteger expression = SysmlFactory.eINSTANCE.createLiteralInteger();
        value.getOwnedRelatedElement().add(expression);
        attribute.getOwnedRelationship().add(value);
        IEMFEditingContext editingContext = mock(IEMFEditingContext.class);
        when(editingContext.getDomain()).thenReturn(new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack(), context));

        var properties = new ExpressionPropertiesInput(new FeatureValueExpressionPropertiesInput(false, false));
        var result = new SysMLExpressionEditor(this.parsingService).editExpression(editingContext, attribute, expression, "unknownName", properties);

        assertThat(result.createdExpression()).isNull();
        assertThat(result.messages()).anySatisfy(message -> {
            assertThat(message.body()).contains("unknownName");
            assertThat(message.level()).isEqualTo(MessageLevel.WARNING);
        });
        assertThat(attribute.getOwnedRelationship()).containsExactly(value);
        assertThat(value.getOwnedRelatedElement()).containsExactly(expression);
        assertThat(value.isIsDefault()).isTrue();
        assertThat(value.isIsInitial()).isTrue();
    }

    /**
     * Creates a minimal context with stable resource URIs for reference serialization.
     *
     * @return the project context
     */
    private ResourceSet context() {
        ResourceSet context = new ResourceSetImpl();
        context.getPackageRegistry().put(SysmlPackage.eNS_URI, SysmlPackage.eINSTANCE);
        Resource resource = new XMIResourceImpl(URI.createURI("memory:/project.xmi"));
        resource.getContents().add(SysmlFactory.eINSTANCE.createNamespace());
        context.getResources().add(resource);
        return context;
    }

    /**
     * Adds a named member to a namespace.
     *
     * @param parent the owning namespace
     * @param child the member
     */
    private void own(Namespace parent, Element child) {
        OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
        membership.getOwnedRelatedElement().add(child);
        parent.getOwnedRelationship().add(membership);
    }

    /**
     * Parses text as either a full document or a contextual fragment.
     *
     * @param context the project resources
     * @param parent the optional insertion parent
     * @param text the textual input
     * @return the converted model and messages
     */
    /**
     * Imports a text as a document of its own, as uploading a model does.
     *
     * @param context the resource set holding the documents
     * @param name the name of the document
     * @param text the textual content of the document
     */
    private void addDocument(ResourceSet context, String name, String text) {
        var imported = this.parse(context, null, text);
        assertThat(imported.messages()).isEmpty();
        var document = new XMIResourceImpl(URI.createURI("memory:/" + name + ".xmi"));
        context.getResources().add(document);
        document.getContents().add(imported.root());
    }

    /**
     * Saves a model and loads it again, as a project does: it loses the wording recorded at import and its transient
     * features.
     *
     * @param context the resource set to load the model in
     * @param root the model to save
     * @param name the name of the reloaded resource
     * @return the reloaded resource
     * @throws IOException if the model cannot be saved or loaded
     */
    private Resource reload(ResourceSet context, Element root, String name) throws IOException {
        var saved = new XMIResourceImpl(URI.createURI("memory:/" + name + "-saved.xmi"));
        context.getResources().add(saved);
        saved.getContents().add(root);
        var bytes = new ByteArrayOutputStream();
        saved.save(bytes, Map.of());
        context.getResources().remove(saved);
        var reloaded = new XMIResourceImpl(URI.createURI("memory:/" + name + ".xmi"));
        context.getResources().add(reloaded);
        reloaded.load(new ByteArrayInputStream(bytes.toByteArray()), Map.of());
        return reloaded;
    }

    /**
     * Exports a document as the textual editor shows it, and reads the text back as the editor saves it: as a draft
     * replacing the document. Reading it back without diagnostics is not enough, since a name can designate another
     * element than the one it was written for: every reference of the draft must designate what the model references.
     *
     * @param document the document to export
     * @return the exported text
     */
    private String assertExportKeepsReferenceTargets(Resource document) {
        Element root = (Element) document.getContents().get(0);
        String text = new SysONTextSerializer().serialize(root);

        var draft = this.parsingService.parseDocumentDraft(document, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));

        assertThat(draft.messages()).as(text).isEmpty();
        assertThat(this.referenceTargets(draft.root())).as(text).containsExactlyElementsOf(this.referenceTargets(root));
        return text;
    }

    /**
     * Describes the cross-references of every relationship of a model by the containment path of the relationship and
     * its target: the containment path of a target in the model, the qualified name of a target outside it.
     *
     * @param root the model
     * @return a description of each reference target, in containment order
     */
    private List<String> referenceTargets(Element root) {
        List<String> targets = new ArrayList<>();
        root.eAllContents().forEachRemaining(object -> {
            if (object instanceof Relationship relationship) {
                for (EReference reference : relationship.eClass().getEAllReferences()) {
                    if (!reference.isContainment() && !reference.isContainer() && !reference.isDerived() && reference.isChangeable()) {
                        Object value = relationship.eGet(reference);
                        List<?> values = List.of();
                        if (value instanceof List<?> list) {
                            values = list;
                        } else if (value != null) {
                            values = List.of(value);
                        }
                        values.forEach(target -> targets.add(this.containmentPath(relationship, root) + "." + reference.getName() + " -> " + this.describe((EObject) target, root)));
                    }
                }
            }
        });
        return targets;
    }

    /** Names a reference target by its path in the model, else by its qualified name, else by its URI. */
    private String describe(EObject target, Element root) {
        String description;
        if (EcoreUtil.isAncestor(root, target)) {
            description = "/" + this.containmentPath(target, root);
        } else if (target instanceof Element element && element.getQualifiedName() != null) {
            description = element.getQualifiedName();
        } else {
            description = EcoreUtil.getURI(target).toString();
        }
        return description;
    }

    /** Returns the path of an object below the root: the declared name of each container, else its kind and position. */
    private String containmentPath(EObject object, EObject root) {
        List<String> segments = new ArrayList<>();
        for (EObject current = object; current != null && current != root; current = current.eContainer()) {
            String segment = null;
            if (current instanceof Element element) {
                segment = element.getDeclaredName();
            }
            if (segment == null) {
                segment = current.eClass().getName() + "#" + current.eContainer().eContents().indexOf(current);
            }
            segments.add(segment);
        }
        return String.join("/", segments.reversed());
    }

    private SysMLParsingResult parse(ResourceSet context, Element parent, String text) {
        return this.parsingService.parseAndLink(context, parent, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Finds a kind of element without depending on derived metamodel navigation.
     *
     * @param <T> the expected type
     * @param root the model root
     * @param type the expected type
     * @return the matching objects
     */
    private <T> List<T> all(EObject root, java.lang.Class<T> type) {
        List<T> matches = new ArrayList<>();
        root.eAllContents().forEachRemaining(object -> {
            if (type.isInstance(object)) {
                matches.add(type.cast(object));
            }
        });
        return matches;
    }
}
