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
package org.eclipse.syson.application.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.sirius.components.core.api.IEditingContextSearchService;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.emf.ResourceMetadataAdapter;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.web.application.document.services.LoadingReport;
import org.eclipse.sirius.web.application.document.services.api.ExternalResourceLoadingResult;
import org.eclipse.sirius.web.application.editingcontext.services.api.IResourceLoader;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.metamodel.services.textual.SysONTextSerializer;
import org.eclipse.syson.sysml.upload.SysMLExternalResourceLoaderService;
import org.eclipse.syson.sysml.util.VirtualLinkAdapter;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Checks semantic feature deletion through the application's Explorer edit service and a loaded editing context.
 *
 * @author adaussy
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class FeatureDeletionIntegrationTests extends AbstractIntegrationTests {

    private static final String A_FEATURE_NAME = "a";

    private static final String B_FEATURE_NAME = "b";

    private static final String C_NAME = "C";

    private static final String B_NAME = "B";

    @Autowired
    private IEditingContextSearchService editingContextSearchService;

    @Autowired
    private SysMLv2EditService editService;

    @Autowired
    private SysMLExternalResourceLoaderService resourceLoader;

    @Autowired
    private IResourceLoader documentResourceLoader;

    @Autowired
    private IFeedbackMessageService feedbackMessageService;

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a cycle crossing the deletion scope, WHEN the Explorer edit service deletes one participant, THEN the entire model is preserved and feedback identifies every cycle participant")
    public void cancelPartialCycleDeletionAndReportQualifiedCycle() {
        // GIVEN this parsed SysML model; a programmatic a -> c redefinition closes the invalid cycle afterwards.
        String model = """
                package Model {
                    part unaffected;
                    part def Base {
                        part a;
                    }
                    part def Middle :> Base {
                        part b redefines a;
                    }
                    part def Leaf :> Middle {
                        part c redefines b;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        resource.eAdapters().add(new ResourceMetadataAdapter("cycle-deletion", false));
        Feature a = this.findFeature(resource, A_FEATURE_NAME);
        Feature b = this.findFeature(resource, B_FEATURE_NAME);
        Feature c = this.findFeature(resource, "c");
        Redefinition aToC = this.addRedefinition(a, c);
        Redefinition bToA = b.getOwnedRedefinition().getFirst();
        Redefinition cToB = c.getOwnedRedefinition().getFirst();
        List<Element> before = EMFUtils.allContainedObjectOfType(resource, Element.class).toList();

        // The application's feedback service is request-scoped; complete this request even if an assertion fails.
        ServletRequestAttributes request = new ServletRequestAttributes(new MockHttpServletRequest());
        RequestContextHolder.setRequestAttributes(request);
        try {
            // WHEN only b is selected, a and c survive, so deleting part of the cycle cancels the whole plan.
            this.editService.delete(b);

            // THEN all original objects and relationship instances remain, with no deletion or redirection applied.
            assertThat(EMFUtils.allContainedObjectOfType(resource, Element.class).toList()).containsExactlyElementsOf(before);
            assertThat(a.getOwnedRedefinition()).containsExactly(aToC);
            assertThat(b.getOwnedRedefinition()).containsExactly(bToA);
            assertThat(c.getOwnedRedefinition()).containsExactly(cToB);
            assertThat(aToC.getRedefinedFeature()).isSameAs(c);
            assertThat(bToA.getRedefinedFeature()).isSameAs(a);
            assertThat(cToB.getRedefinedFeature()).isSameAs(b);
            assertThat(this.feedbackMessageService.getFeedbackMessages()).anySatisfy(message -> {
                assertThat(message.level()).isEqualTo(MessageLevel.WARNING);
                assertThat(message.body()).contains("Deletion of 'cycle-deletion/Model::Middle::b' was cancelled",
                        "cycle-deletion/Model::Base::a -> cycle-deletion/Model::Leaf::c -> cycle-deletion/Model::Middle::b -> cycle-deletion/Model::Base::a",
                        "No model elements were deleted");
            });
        } finally {
            request.requestCompleted();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a container owning an entire redefinition cycle, WHEN the Explorer edit service deletes it, THEN the container and every cycle participant are removed")
    public void deleteContainerWithEntireRedefinitionCycle() {
        // GIVEN this parsed SysML model; adding a -> c programmatically closes the invalid redefinition cycle.
        String model = """
                package Model {
                    part def Base {
                        part a;
                    }
                    part def Middle :> Base {
                        part b redefines a;
                    }
                    part def Leaf :> Middle {
                        part c redefines b;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Package owner = EMFUtils.allContainedObjectOfType(resource, Package.class).findFirst().orElseThrow();
        Feature a = this.findFeature(resource, A_FEATURE_NAME);
        Feature b = this.findFeature(resource, B_FEATURE_NAME);
        Feature c = this.findFeature(resource, "c");
        this.addRedefinition(a, c);

        // WHEN removing Model, all participants of a -> c -> b -> a belong to the deletion scope.
        this.editService.delete(owner);

        // THEN the entire cycle is removed rather than blocking a deletion that leaves no cyclic feature behind.
        assertThat(owner.eResource()).isNull();
        assertThat(a.eResource()).isNull();
        assertThat(b.eResource()).isNull();
        assertThat(c.eResource()).isNull();
        assertThat(EMFUtils.allContainedObjectOfType(resource, Feature.class)).isEmpty();
        assertThat(EMFUtils.allContainedObjectOfType(resource, Package.class)).isEmpty();
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN several intermediate features in a shared acyclic chain, WHEN their package is deleted, THEN every surviving relationship is redirected to its surviving ancestor")
    public void redirectSeveralIntermediatesInAcyclicChain() {
        // GIVEN the review's SysML model, with the two intermediate features inside Discard.
        String model = """
                package CycleCheckDemo {
                    part def Keep0 {
                        part k0;
                    }

                    package Discard {
                        part def Drop1 :> Keep0 {
                            part d1 redefines Keep0::k0;
                        }
                        part def Drop2 :> Keep1 {
                            part d2 redefines Keep1::k1;
                        }
                    }

                    part def Keep1 :> Discard::Drop1, Keep0 {
                        part k1 redefines Discard::Drop1::d1;
                    }
                    part def Keep2 :> Discard::Drop2, Keep1 {
                        part k2 redefines Discard::Drop2::d2;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Package discard = EMFUtils.allContainedObjectOfType(resource, Package.class)
                .filter(pkg -> "Discard".equals(pkg.getDeclaredName())).findFirst().orElseThrow();
        Feature k0 = this.findFeature(resource, "k0");
        Feature k1 = this.findFeature(resource, "k1");
        Feature k2 = this.findFeature(resource, "k2");
        Redefinition first = k1.getOwnedRedefinition().getFirst();
        Redefinition second = k2.getOwnedRedefinition().getFirst();

        // WHEN removing both intermediates at once, the overlapping dependency paths are checked in one analysis.
        this.editService.delete(discard);

        // THEN the same surviving relationships reconnect k1 to k0 and k2 to k1.
        assertThat(discard.eResource()).isNull();
        assertThat(k1.getOwnedRedefinition()).containsExactly(first);
        assertThat(k2.getOwnedRedefinition()).containsExactly(second);
        assertThat(first.getRedefinedFeature()).isSameAs(k0);
        assertThat(second.getRedefinedFeature()).isSameAs(k1);
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN imported inherited features in a loaded editing context, WHEN the Explorer edit service deletes the root, THEN its transitive redefinitions are deleted")
    public void deleteRootFeatureThroughEditService() {
        // GIVEN this SysML model, parsed and linked inside the real application editing context.
        String model = """
                package Deletion {
                    part def A {
                        part a;
                    }
                    part def B :> A {
                        part b redefines a;
                    }
                    part def C :> B {
                        part c redefines b;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Feature a = this.findFeature(resource, A_FEATURE_NAME);
        Feature b = this.findFeature(resource, B_FEATURE_NAME);
        Feature c = this.findFeature(resource, "c");
        assertThat(ECrossReferenceAdapter.getCrossReferenceAdapter(a)).isNotNull();
        assertThat(b.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(a);
        assertThat(c.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(b);

        // WHEN the application edit service deletes the base feature, using Sirius Web's inverse-reference adapter.
        this.editService.delete(a);

        // THEN all three feature memberships are removed while their definitions remain in the document.
        assertThat(this.findDefinition(resource, "A").getOwnedFeature()).isEmpty();
        assertThat(this.findDefinition(resource, B_NAME).getOwnedFeature()).isEmpty();
        assertThat(this.findDefinition(resource, C_NAME).getOwnedFeature()).isEmpty();
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN imported inherited redefinitions, WHEN the Explorer edit service deletes the intermediate feature, THEN the leaf's existing relationship targets the base")
    public void redirectIntermediateFeatureThroughEditService() {
        // GIVEN this SysML model, whose leaf has local nested content to preserve.
        String model = """
                package Deletion {
                    part def A {
                        part a;
                    }
                    part def B :> A {
                        part b redefines a;
                    }
                    part def C :> B {
                        part c redefines b {
                            part nested;
                        }
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Feature a = this.findFeature(resource, A_FEATURE_NAME);
        Feature b = this.findFeature(resource, B_FEATURE_NAME);
        Feature c = this.findFeature(resource, "c");
        Feature nested = this.findFeature(resource, "nested");
        Redefinition original = c.getOwnedRedefinition().getFirst();
        assertThat(original.getRedefinedFeature()).isSameAs(b);

        // WHEN deleting the intermediate feature through the application's actual edit service.
        this.editService.delete(b);

        // THEN the same relationship and local content survive; inherited feature computation exposes a again.
        assertThat(c.getOwnedRedefinition()).containsExactly(original);
        assertThat(original.getRedefinedFeature()).isSameAs(a);
        assertThat(c.getOwnedFeature()).containsExactly(nested);
        assertThat(this.findDefinition(resource, B_NAME).getOwnedFeature()).isEmpty();
        assertThat(this.findDefinition(resource, B_NAME).getFeature()).contains(a);
        assertThat(c.eResource()).isSameAs(resource);
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN inherited overrides and package-level redefinitions, WHEN the Explorer edit service deletes the base package, THEN both redefinition chains are deleted")
    public void deleteOwnerOfRootFeatureThroughEditService() {
        // GIVEN this SysML model, with both roots inside a separately deletable package.
        String model = """
                package Removed {
                    part def A {
                        part a;
                    }
                    part original;
                }
                package Kept {
                    part def B :> Removed::A {
                        part b redefines a;
                    }
                    part def C :> B {
                        part c redefines b;
                    }
                    part separate;
                    part later;
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Package removed = EMFUtils.allContainedObjectOfType(resource, Package.class)
                .filter(pkg -> "Removed".equals(pkg.getDeclaredName())).findFirst().orElseThrow();
        PartDefinition b = this.findDefinition(resource, B_NAME);
        PartDefinition c = this.findDefinition(resource, C_NAME);
        Feature source = this.findFeature(resource, A_FEATURE_NAME);
        Feature dependent = this.findFeature(resource, B_FEATURE_NAME);
        Feature original = this.findFeature(resource, "original");
        Feature separate = this.findFeature(resource, "separate");
        Feature later = this.findFeature(resource, "later");
        // EMF adds separate -> original and later -> separate. The linker rejects these package-level redefinitions.
        this.addRedefinition(separate, original);
        this.addRedefinition(later, separate);
        assertThat(dependent.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(source);
        assertThat(separate.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(original);

        // WHEN the application deletes the package containing both roots.
        this.editService.delete(removed);

        // THEN both chains are deleted, and their owners in Kept remain in the model.
        assertThat(removed.eResource()).isNull();
        assertThat(b.eResource()).isSameAs(resource);
        assertThat(c.eResource()).isSameAs(resource);
        assertThat(b.getOwnedFeature()).isEmpty();
        assertThat(c.getOwnedFeature()).isEmpty();
        assertThat(separate.eResource()).isNull();
        assertThat(later.eResource()).isNull();
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN features inherited through typing and subsetting, WHEN the original feature is deleted, THEN the specialized usages lose all dependent redefinitions")
    public void deleteInheritedOverridesThroughTypingAndSubsetting() {
        // GIVEN this SysML model with two nested features inherited through different kinds of specialization.
        String model = """
                package Model {
                    part def Base {
                        part a;
                    }
                    part typed : Base {
                        part b redefines a;
                        part local;
                    }
                    part specialized :> typed {
                        part c redefines b;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Feature source = this.findFeature(resource, A_FEATURE_NAME);
        Feature typed = this.findFeature(resource, "typed");
        Feature specialized = this.findFeature(resource, "specialized");
        Feature b = this.findFeature(resource, B_FEATURE_NAME);
        Feature c = this.findFeature(resource, "c");
        Feature local = this.findFeature(resource, "local");
        // EMF also adds local -> b within typed to exercise the cascade through an existing same-context link.
        this.addRedefinition(local, b);
        assertThat(b.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(source);
        assertThat(c.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(b);
        assertThat(local.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(b);

        // WHEN deleting the member inherited through both kinds of specialization.
        this.editService.delete(source);

        // THEN b, c and local disappear, and their owning usages survive.
        assertThat(b.eResource()).isNull();
        assertThat(c.eResource()).isNull();
        assertThat(typed.getOwnedFeature()).isEmpty();
        assertThat(specialized.getOwnedFeature()).isEmpty();
        assertThat(local.eResource()).isNull();
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an action with positional redefinitions, WHEN the middle input is cleared and the document reloaded, THEN its slot and later mappings persist")
    public void clearImplicitParameterThroughEditService() throws IOException {
        // GIVEN this reduced version of the reported model. The action and the ports inherit their names.
        String model = """
                package Package1 {
                    package Example {
                        part def PD1 {
                            part partPD3 : PD3;
                        }
                        part def PD3 {
                            action a1 : A1;
                        }
                        action def A1 {
                            in ref port p1 {
                                attribute p1a1;
                            }
                            in ref port p2 {
                                attribute p2a1;
                            }
                            out ref port p3 {
                                attribute p3a1;
                            }
                        }
                        ref part part3 : PD1 {
                            part :>> partPD3 {
                                action :>> a1 {
                                    in ref port;
                                    in ref port {
                                        attribute :>> p2a1;
                                    }
                                    out ref port {
                                        attribute :>> p3a1;
                                    }
                                }
                            }
                        }
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        resource.setURI(URI.createURI("sirius:///" + UUID.randomUUID()));
        Feature part3 = this.findFeature(resource, "part3");
        Feature partPD3 = part3.getOwnedFeature().getFirst();
        Feature a1 = partPD3.getOwnedFeature().getFirst();
        Feature p2 = a1.getOwnedFeature().get(1);
        Feature inheritedP2 = this.findFeature(resource, "p2");
        Feature p3 = a1.getOwnedFeature().getLast();
        Feature inheritedP3 = this.findFeature(resource, "p3");
        FeatureMembership p2Membership = p2.getOwningFeatureMembership();
        List<String> a1ParameterIds = p2.getOwningType().getOwnedFeature().stream().map(Feature::getElementId).toList();
        assertThat(p2.getDeclaredName()).isNull();
        assertThat(p2.effectiveName()).isEqualTo("p2");
        assertThat(p2.getOwnedFeature()).hasSize(1);
        assertThat(p2.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(inheritedP2);

        // WHEN deleting the selected middle input in a request, where Sirius Web collects the feedback.
        RequestAttributes previousRequest = RequestContextHolder.getRequestAttributes();
        ServletRequestAttributes request = new ServletRequestAttributes(new MockHttpServletRequest());
        RequestContextHolder.setRequestAttributes(request);
        try {
            this.editService.delete(p2);

            // THEN the same input stays in place, the positional mapping is stable, and the warning identifies its local path.
            assertThat(p2.getOwningFeatureMembership()).isSameAs(p2Membership);
            assertThat(p2.getDeclaredName()).isNull();
            assertThat(p2.getOwnedFeature()).isEmpty();
            assertThat(p2.effectiveName()).isEqualTo(inheritedP2.effectiveName());
            assertThat(p3.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(inheritedP3);
            assertThat(this.feedbackMessageService.getFeedbackMessages().stream()
                    .filter(message -> message.level() == MessageLevel.WARNING).map(message -> message.body()).toList())
                    .containsExactly("Parameter 'Package1::Example::part3::partPD3::a1::p2' could not be deleted because it would shift a later redefined parameter in the signature."
                            + " Its local configuration was cleared.");
        } finally {
            RequestContextHolder.setRequestAttributes(previousRequest);
            request.requestCompleted();
        }

        // WHEN saving the confirmed model and reloading the document through the application resource loader.
        ByteArrayOutputStream saved = new ByteArrayOutputStream();
        resource.save(saved, Map.of());
        ResourceSet resourceSet = context.getDomain().getResourceSet();
        resourceSet.getResources().remove(resource);
        Resource reloaded = this.documentResourceLoader.toResource(resourceSet, resource.getURI().lastSegment(), "feature-deletion.sysml",
                saved.toString(StandardCharsets.UTF_8), false, false).orElseThrow();

        // THEN the same IDs occupy the same slots, and implicit targets are recomputed from the reloaded model.
        Feature reloadedA1 = this.findFeature(reloaded, "part3").getOwnedFeature().getFirst().getOwnedFeature().getFirst();
        List<Feature> reloadedA1Parameters = reloadedA1.getOwnedFeature();
        Feature reloadedP3 = reloadedA1Parameters.getLast();
        Feature reloadedP2 = reloadedA1Parameters.get(1);
        assertThat(reloadedA1Parameters).extracting(Feature::getElementId).containsExactlyElementsOf(a1ParameterIds);
        assertThat(reloadedP2.getDeclaredName()).isNull();
        assertThat(reloadedP2.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(this.findFeature(reloaded, "p2"));
        assertThat(reloadedP3.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(this.findFeature(reloaded, "p3"));
    }

    @ParameterizedTest(name = "Materialized implicit relationships: {0}")
    @ValueSource(booleans = { false, true })
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an entry action implicitly redefining the library action, WHEN deleting it, THEN its dependent relies on its implicit role without storing a library redefinition")
    public void redirectThroughImplicitEntryAction(boolean materialized) {
        // GIVEN this SysML model, with the same semantic relationships in both storage variants.
        String model = """
                package Model {
                    state def Parent {
                        entry action middleEntry;
                    }
                    state def Child :> Parent {
                        entry action leafEntry redefines Parent::middleEntry;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Feature middleEntry = this.findFeature(resource, "middleEntry");
        Feature leafEntry = this.findFeature(resource, "leafEntry");
        Redefinition leafEntryRedefinition = leafEntry.getOwnedRedefinition().getFirst();
        // The entry role requires middleEntry to redefine States::StateAction::entryAction without an explicit clause.
        List<Specialization> impliedSpecializations = middleEntry.getOwnedSpecialization().stream().filter(Specialization::isIsImplied).toList();
        Redefinition impliedRedefinition = impliedSpecializations.stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .findFirst().orElseThrow();
        Feature entryAction = impliedRedefinition.getRedefinedFeature();
        assertThat(entryAction.getDeclaredName()).isEqualTo("entryAction");
        assertThat(entryAction.getOwningType().getDeclaredName()).isEqualTo("StateAction");
        assertThat(middleEntry.getDirection()).isNull();
        assertThat(leafEntryRedefinition.getRedefinedFeature()).isSameAs(middleEntry);
        if (materialized) {
            // Store the relationships actually inferred by SysON, as an interchange file may do.
            middleEntry.getOwnedRelationship().addAll(impliedSpecializations);
            middleEntry.setIsImpliedIncluded(true);
        }

        // WHEN deleting the intermediate entry action through the application's edit service.
        this.editService.delete(middleEntry);

        // THEN the dependent survives, but its explicit link is removed because its entry role supplies the same target.
        assertThat(middleEntry.eResource()).isNull();
        assertThat(leafEntry.eResource()).isSameAs(resource);
        assertThat(leafEntryRedefinition.eContainer()).isNull();
        assertThat(leafEntry.getOwnedRelationship()).noneMatch(Redefinition.class::isInstance);
        assertThat(leafEntry.getOwnedRedefinition()).isEmpty();
        List<Redefinition> redefinitions = leafEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .toList();
        assertThat(redefinitions).singleElement().satisfies(redefinition -> {
            assertThat(redefinition.isIsImplied()).isTrue();
            assertThat(redefinition.getRedefinedFeature()).isSameAs(entryAction);
            assertThat(redefinition.eContainer()).isNull();
            assertThat(redefinition.eAdapters()).anyMatch(VirtualLinkAdapter.class::isInstance);
        });
        List<Redefinition> recomputedRedefinitions = leafEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .toList();
        assertThat(recomputedRedefinitions)
                .singleElement().satisfies(redefinition -> {
                    assertThat(redefinition).isNotSameAs(redefinitions.getFirst());
                    assertThat(redefinition.getRedefinedFeature()).isSameAs(entryAction);
                });
        assertThat(entryAction.eResource()).isNotNull();
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an entry action redefining two parent entries, WHEN deleting their package, THEN its role supplies one implicit library target without exporting explicit duplicates")
    public void inferEntryRoleAfterDeletingBothTargets() {
        // GIVEN the review model, with two explicit links suppressing leaf's implicit entry-role redefinition.
        String model = """
                package EntryActions {
                    package ToDelete {
                        state def Left {
                            entry action leftEntry;
                        }
                        state def Right {
                            entry action rightEntry;
                        }
                    }
                    state def Survivor :> ToDelete::Left, ToDelete::Right {
                        entry action leaf
                            redefines ToDelete::Left::leftEntry, ToDelete::Right::rightEntry;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Package toDelete = EMFUtils.allContainedObjectOfType(resource, Package.class)
                .filter(pkg -> "ToDelete".equals(pkg.getDeclaredName()))
                .findFirst()
                .orElseThrow();
        Feature leaf = this.findFeature(resource, "leaf");
        Feature leftEntry = this.findFeature(resource, "leftEntry");
        Feature entryAction = leftEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .map(Redefinition::getRedefinedFeature)
                .findFirst()
                .orElseThrow();
        List<Redefinition> obsoleteLinks = List.copyOf(leaf.getOwnedRedefinition());
        assertThat(obsoleteLinks).hasSize(2);

        // WHEN the application deletes both parents together, inference must exclude both obsolete links at once.
        this.editService.delete(toDelete);
        String exported = new SysONTextSerializer().serialize((Element) resource.getContents().getFirst());

        // THEN export contains the surviving entry action without an explicit library redefinition.
        assertThat(exported).contains("entry action leaf").doesNotContain("entryAction", "leftEntry", "rightEntry");
        assertThat(toDelete.eResource()).isNull();
        assertThat(leaf.eResource()).isSameAs(resource);
        assertThat(obsoleteLinks).allSatisfy(link -> assertThat(link.eContainer()).isNull());
        assertThat(leaf.getOwnedRelationship()).noneMatch(Redefinition.class::isInstance);
        List<Redefinition> inferredLinks = leaf.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .toList();
        assertThat(inferredLinks).singleElement().satisfies(link -> {
            assertThat(link.isIsImplied()).isTrue();
            assertThat(link.getRedefinedFeature()).isSameAs(entryAction);
        });
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an ordinary action redefining two parent entries, WHEN deleting their package, THEN one explicit link to the common library target remains")
    public void retainOneExplicitReplacementForBothTargets() {
        // GIVEN an ordinary action has no entry role and therefore needs an explicit replacement target.
        String model = """
                package EntryActions {
                    package ToDelete {
                        state def Left {
                            entry action leftEntry;
                        }
                        state def Right {
                            entry action rightEntry;
                        }
                    }
                    state def Survivor :> ToDelete::Left, ToDelete::Right {
                        action leaf
                            redefines ToDelete::Left::leftEntry, ToDelete::Right::rightEntry;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Package toDelete = EMFUtils.allContainedObjectOfType(resource, Package.class)
                .filter(pkg -> "ToDelete".equals(pkg.getDeclaredName()))
                .findFirst()
                .orElseThrow();
        Feature leaf = this.findFeature(resource, "leaf");
        Feature leftEntry = this.findFeature(resource, "leftEntry");
        Feature entryAction = leftEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .map(Redefinition::getRedefinedFeature)
                .findFirst()
                .orElseThrow();
        List<Redefinition> originalLinks = List.copyOf(leaf.getOwnedRedefinition());
        assertThat(originalLinks).hasSize(2);

        // WHEN both obsolete targets disappear, both redirection paths converge on the same library feature.
        this.editService.delete(toDelete);

        // THEN exactly one original relationship is retained and retargeted; the redundant relationship is detached.
        assertThat(toDelete.eResource()).isNull();
        assertThat(leaf.eResource()).isSameAs(resource);
        assertThat(leaf.getOwnedRedefinition()).singleElement().satisfies(link -> {
            assertThat(originalLinks).contains(link);
            assertThat(link.isIsImplied()).isFalse();
            assertThat(link.getRedefinedFeature()).isSameAs(entryAction);
        });
        assertThat(originalLinks.stream().filter(link -> link.eContainer() == null)).hasSize(1);
        String exported = new SysONTextSerializer().serialize((Element) resource.getContents().getFirst());
        assertThat(exported).containsOnlyOnce("entryAction");
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an ordinary action redefining a parent's entry action, WHEN deleting the parent's entry, THEN the dependent keeps an explicit link because its role cannot imply the replacement")
    public void retainExplicitRedefinitionWithoutImplicitEntryRole() {
        // GIVEN this SysML model. Child::dependent has no entry role and needs its explicit redefinition.
        String model = """
                package Model {
                    state def Parent {
                        entry action middleEntry;
                    }
                    state def Child :> Parent {
                        action dependent redefines Parent::middleEntry;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Feature middleEntry = this.findFeature(resource, "middleEntry");
        Feature dependent = this.findFeature(resource, "dependent");
        Redefinition dependentRedefinition = dependent.getOwnedRedefinition().getFirst();
        Feature entryAction = middleEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .map(Redefinition::getRedefinedFeature)
                .findFirst().orElseThrow();
        assertThat(dependentRedefinition.getRedefinedFeature()).isSameAs(middleEntry);

        // WHEN removing the intermediate entry action.
        this.editService.delete(middleEntry);

        // THEN the same stored relationship is redirected; dropping it would lose the dependent's redefinition.
        assertThat(middleEntry.eResource()).isNull();
        assertThat(dependent.eResource()).isSameAs(resource);
        assertThat(dependent.getOwnedRedefinition()).containsExactly(dependentRedefinition);
        assertThat(dependentRedefinition.eContainer()).isSameAs(dependent);
        assertThat(dependentRedefinition.isIsImplied()).isFalse();
        assertThat(dependentRedefinition.getRedefinedFeature()).isSameAs(entryAction);
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN state entry actions without explicit redefinitions, WHEN deleting the parent's entry, THEN the child's sole implicit redefinition is recomputed without being stored")
    public void recomputeImplicitEntryActionWithoutStoredRedefinition() {
        // GIVEN this SysML model. Each entry role independently implies a link to States::StateAction::entryAction.
        // Child::leafEntry has no explicit link to Parent::middleEntry.
        String model = """
                package Model {
                    state def Parent {
                        entry action middleEntry;
                    }
                    state def Child :> Parent {
                        entry action leafEntry;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.importModel(context, model);
        Feature middleEntry = this.findFeature(resource, "middleEntry");
        Feature leafEntry = this.findFeature(resource, "leafEntry");
        Redefinition initialRedefinition = leafEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .findFirst().orElseThrow();
        Feature entryAction = initialRedefinition.getRedefinedFeature();
        assertThat(entryAction.getDeclaredName()).isEqualTo("entryAction");
        assertThat(entryAction.getOwningType().getDeclaredName()).isEqualTo("StateAction");
        assertThat(leafEntry.getOwnedRedefinition()).isEmpty();

        // WHEN deleting the parent's local entry action, leaving the child's entry role in place.
        this.editService.delete(middleEntry);

        // THEN the child's link is recreated virtually at each query, always with the same library target.
        assertThat(middleEntry.eResource()).isNull();
        assertThat(leafEntry.eResource()).isSameAs(resource);
        List<Redefinition> redefinitions = leafEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .toList();
        assertThat(redefinitions).singleElement().satisfies(redefinition -> {
            assertThat(redefinition).isNotSameAs(initialRedefinition);
            assertThat(redefinition.isIsImplied()).isTrue();
            assertThat(redefinition.getRedefinedFeature()).isSameAs(entryAction);
            assertThat(redefinition.eContainer()).isNull();
            assertThat(redefinition.getOwningRelatedElement()).isSameAs(leafEntry);
            assertThat(redefinition.eAdapters()).anyMatch(VirtualLinkAdapter.class::isInstance);
        });
        List<Redefinition> recomputedRedefinitions = leafEntry.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .toList();
        assertThat(recomputedRedefinitions)
                .singleElement().satisfies(redefinition -> {
                    assertThat(redefinition).isNotSameAs(redefinitions.getFirst());
                    assertThat(redefinition.getRedefinedFeature()).isSameAs(entryAction);
                });
        assertThat(leafEntry.getOwnedRelationship()).noneMatch(Redefinition.class::isInstance);
        assertThat(leafEntry.getOwnedRedefinition()).isEmpty();
    }

    /**
     * Adds the abstract-syntax link represented by the following clause on an existing feature:
     * <pre>
     * part $redefining redefines $target;
     * </pre>
     * The fixture inserts only the link, leaving the two declarations and their owners in place.
     * The linked pair may be semantically invalid so the deletion service can be tested on existing malformed models.
     *
     * @param redefining
     *            the existing feature represented by $redefining
     * @param target
     *            the existing feature represented by $target
     * @return the new explicit redefinition
     */
    private Redefinition addRedefinition(Feature redefining, Feature target) {
        Redefinition relationship = SysmlFactory.eINSTANCE.createRedefinition();
        redefining.getOwnedRelationship().add(relationship);
        relationship.setRedefiningFeature(redefining);
        relationship.setRedefinedFeature(target);
        return relationship;
    }

    /**
     * Imports the complete SysML file supplied by the test into the loaded editing context:
     * <pre>
     * $model
     * </pre>
     * Parsing and linking create the declarations and relationships; no additional fixture elements are added.
     *
     * @param context
     *            the application's loaded editing context, including its library resources and inverse adapter
     * @param model
     *            the complete textual content represented by $model
     * @return the attached resource containing the parsed and linked model
     */
    private Resource importModel(IEMFEditingContext context, String model) {
        ExternalResourceLoadingResult imported = this.resourceLoader.getResource(
                new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)), URI.createURI("upload:/feature-deletion.sysml"),
                context.getDomain().getResourceSet(), false).orElseThrow();
        assertThat(((LoadingReport) imported.loadingReport()).content()).isEmpty();
        return imported.resource();
    }

    private Feature findFeature(Resource resource, String name) {
        return EMFUtils.allContainedObjectOfType(resource, Feature.class)
                .filter(feature -> name.equals(feature.getDeclaredName()))
                .findFirst().orElseThrow();
    }

    private PartDefinition findDefinition(Resource resource, String name) {
        return EMFUtils.allContainedObjectOfType(resource, PartDefinition.class)
                .filter(definition -> name.equals(definition.getDeclaredName()))
                .findFirst().orElseThrow();
    }
}
