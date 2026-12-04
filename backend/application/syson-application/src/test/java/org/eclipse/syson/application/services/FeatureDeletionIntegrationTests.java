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
import java.nio.charset.StandardCharsets;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.sirius.components.core.api.IEditingContextSearchService;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.web.application.document.services.LoadingReport;
import org.eclipse.sirius.web.application.document.services.api.ExternalResourceLoadingResult;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.upload.SysMLExternalResourceLoaderService;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks semantic feature deletion through the application's Explorer edit service and a loaded editing context.
 *
 * @author adaussy
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class FeatureDeletionIntegrationTests extends AbstractIntegrationTests {

    private static final String C_NAME = "C";

    private static final String B_NAME = "B";

    @Autowired
    private IEditingContextSearchService editingContextSearchService;

    @Autowired
    private SysMLv2EditService editService;

    @Autowired
    private SysMLExternalResourceLoaderService resourceLoader;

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
        Feature a = this.findFeature(resource, "a");
        Feature b = this.findFeature(resource, "b");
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
        Feature a = this.findFeature(resource, "a");
        Feature b = this.findFeature(resource, "b");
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
        Feature source = this.findFeature(resource, "a");
        Feature dependent = this.findFeature(resource, "b");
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
        Feature source = this.findFeature(resource, "a");
        Feature typed = this.findFeature(resource, "typed");
        Feature specialized = this.findFeature(resource, "specialized");
        Feature b = this.findFeature(resource, "b");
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
