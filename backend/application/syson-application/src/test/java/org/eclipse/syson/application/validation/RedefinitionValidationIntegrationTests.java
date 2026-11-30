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
package org.eclipse.syson.application.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.core.api.ChildCreationDescription;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextSearchService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.web.application.document.services.LoadingReport;
import org.eclipse.sirius.web.application.document.services.api.ExternalResourceLoadingResult;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.application.services.SysMLv2EditService;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.Multiplicity;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.Step;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.upload.SysMLExternalResourceLoaderService;
import org.eclipse.syson.sysml.validation.SysONSysMLValidationService;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks redefinition diagnostics after textual import and Explorer edits.
 *
 * @author adaussy
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class RedefinitionValidationIntegrationTests extends AbstractIntegrationTests {

    private static final String INTEGRITY_RULE = "validateRedefinitionRequiredFeatures";

    @Autowired
    private IEditingContextSearchService editingContextSearchService;

    @Autowired
    private IObjectSearchService objectSearchService;

    @Autowired
    private SysMLv2EditService editService;

    @Autowired
    private SysONSysMLValidationService validationService;

    @Autowired
    private SysMLExternalResourceLoaderService resourceLoader;

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an attribute initialized with an integer literal, WHEN importing and validating it, THEN no positional parameter redefinition diagnostic is reported")
    public void validateImportedAttributeLiteral() {
        // GIVEN the model from the attribute literal import reproducer.
        String model = """
                package Example {
                    part def P {
                        attribute value = 1;
                    }
                }
                """;
        IEMFEditingContext editingContext = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();

        // WHEN importing through the application service and validating the editing context.
        ExternalResourceLoadingResult imported = this.resourceLoader.getResource(new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)),
                URI.createURI("upload:/attribute-literal.sysml"), editingContext.getDomain().getResourceSet(), false).orElseThrow();
        assertThat(((LoadingReport) imported.loadingReport()).content()).isEmpty();
        // Import must create the literal and multiplicity that previously received spurious warnings.
        assertThat(EMFUtils.allContainedObjectOfType(imported.resource(), LiteralInteger.class)).isNotEmpty();
        assertThat(EMFUtils.allContainedObjectOfType(imported.resource(), Multiplicity.class)).isNotEmpty();
        List<Diagnostic> diagnostics = this.validationService.validate(editingContext).stream().map(Diagnostic.class::cast).toList();

        // THEN neither generated element triggers the positional parameter rule; other rules are outside this regression.
        assertThat(diagnostics).extracting(Diagnostic::getSource).doesNotContain("checkFeatureParameterRedefinition");
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a Step parent with two inputs, WHEN the last child input redefines the first parent input, THEN a positional warning identifies that child input")
    public void validateLastParameterOfStepParent() {
        // GIVEN a direct Step parent whose last parameter q must correspond to s, not r.
        String model = """
                package Example {
                    action parentStep {
                        in p;
                        in q;
                    }
                    action childStep :> parentStep {
                        in r;
                        in s :>> parentStep::p;
                    }
                }
                """;
        IEMFEditingContext editingContext = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        ExternalResourceLoadingResult imported = this.resourceLoader.getResource(new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)),
                URI.createURI("upload:/step-last-parameter.sysml"), editingContext.getDomain().getResourceSet(), false).orElseThrow();
        assertThat(((LoadingReport) imported.loadingReport()).content()).isEmpty();
        Step parent = EMFUtils.allContainedObjectOfType(imported.resource(), Step.class)
                .filter(step -> "parentStep".equals(step.getDeclaredName())).findFirst().orElseThrow();
        assertThat(parent.getOwnedFeature()).extracting(Feature::getDeclaredName).containsExactly("p", "q");
        Feature lastInput = EMFUtils.allContainedObjectOfType(imported.resource(), Feature.class)
                .filter(feature -> "s".equals(feature.getDeclaredName())).findFirst().orElseThrow();
        assertThat(lastInput.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(parent.getOwnedFeature().getFirst());

        // WHEN validating the imported model, s is at the final parent position (2) but explicitly targets p (1).
        List<Diagnostic> diagnostics = this.validationService.validate(editingContext).stream()
                .map(Diagnostic.class::cast)
                .filter(diagnostic -> "checkFeatureParameterRedefinition".equals(diagnostic.getSource()))
                .toList();

        // THEN only s receives a positional warning; r's implicit correspondence to p remains valid.
        assertThat(diagnostics).singleElement().satisfies(diagnostic -> {
            assertThat(diagnostic.getSeverity()).isEqualTo(Diagnostic.WARNING);
            assertThat(diagnostic.getData()).isEqualTo(List.of(lastInput));
        });
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a non-end redefining a connection end, WHEN repairing its missing target, THEN end conformance validation resumes")
    public void validateEndConformanceResumesAfterRepair() {
        // GIVEN this model, whose local part deliberately violates end conformance once its target is set.
        String model = """
                connection def Base {
                    end part a;
                    end part b;
                }
                connection def Derived :> Base {
                    part local :>> a;
                }
                """;
        IEMFEditingContext editingContext = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        Resource resource = this.resourceLoader.getResource(new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)),
                URI.createURI("upload:/end-conformance.sysml"), editingContext.getDomain().getResourceSet(), false).orElseThrow().resource();
        Redefinition relation = EMFUtils.allContainedObjectOfType(resource, Redefinition.class)
                .filter(redefinition -> "local".equals(redefinition.getRedefiningFeature().getDeclaredName()))
                .findFirst().orElseThrow();
        Feature target = relation.getRedefinedFeature();
        assertThat(target.getDeclaredName()).isEqualTo("a");
        assertThat(target.isIsEnd()).isTrue();
        assertThat(relation.getRedefiningFeature().isIsEnd()).isFalse();
        // Clear only the target: the local endpoint and the exact relationship object are preserved.
        relation.setRedefinedFeature(null);

        // WHEN validating the incomplete relationship, end conformance must be deferred.
        List<Diagnostic> incomplete = this.getRedefinitionDiagnostics(editingContext, relation);

        // THEN the integrity error is present and the dependent end-conformance diagnostic is absent.
        assertThat(incomplete)
                .extracting(Diagnostic::getSource)
                .contains(INTEGRITY_RULE)
                .doesNotContain("validateRedefinitionEndConformance");

        // WHEN restoring the original Base::a target and validating the same relationship again.
        relation.setRedefinedFeature(target);
        List<Diagnostic> repaired = this.getRedefinitionDiagnostics(editingContext, relation);

        // THEN integrity succeeds and the real end-conformance violation is reported on that relationship.
        assertThat(relation.getRedefinedFeature()).isSameAs(target);
        assertThat(repaired)
                .extracting(Diagnostic::getSource)
                .doesNotContain(INTEGRITY_RULE)
                .contains("validateRedefinitionEndConformance");
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a persisted part, WHEN creating a redefinition through the Explorer edit service, THEN missing endpoints are reported until the relation is completed")
    public void validateRedefinitionCreatedFromExplorer() {
        // GIVEN the persisted example contains Package1::p and Package2::PartDefX.
        // New Relationship > Redefinition creates a relationship without either endpoint.
        IEditingContext editingContext = this.editingContextSearchService.findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID)
                .orElseThrow();
        PartUsage local = (PartUsage) this.objectSearchService.getObject(editingContext, SimpleProjectElementsTestProjectData.SemanticIds.PART_ID)
                .orElseThrow();
        PartDefinition base = (PartDefinition) this.objectSearchService.getObject(editingContext, SimpleProjectElementsTestProjectData.SemanticIds.PART_DEF_ID)
                .orElseThrow();
        assertThat(this.editService.getChildCreationDescriptions(editingContext, SimpleProjectElementsTestProjectData.SemanticIds.PART_ID, null))
                .anySatisfy((ChildCreationDescription description) -> assertThat(description.id())
                        .isEqualTo(SysMLv2EditService.ID_PREFIX + "Redefinition"));

        // WHEN the real application service creates the relationship, its null endpoints remain in the live model.
        Redefinition relation = (Redefinition) this.editService.createChild(editingContext, local, SysMLv2EditService.ID_PREFIX + "Redefinition")
                .orElseThrow();
        List<Diagnostic> incomplete = this.getIntegrityDiagnostics(editingContext);

        // THEN one error identifies the exact relationship instead of reporting its dependent semantic constraints.
        assertThat(relation.getRedefiningFeature())
                .isNull();
        assertThat(relation.getRedefinedFeature())
                .isNull();
        assertThat(incomplete)
                .singleElement()
                .satisfies((Diagnostic diagnostic) -> {
                    assertThat(diagnostic.getSeverity())
                            .isEqualTo(Diagnostic.ERROR);
                    assertThat(diagnostic.getData())
                            .isEqualTo(List.of(relation));
                });
        // Completing only the local endpoint keeps the missing-target error; both endpoints must be present.
        relation.setRedefiningFeature(local);
        assertThat(this.getIntegrityDiagnostics(editingContext))
                .hasSize(1);
        PartUsage source = (PartUsage) this.editService.createChild(editingContext, base, SysMLv2EditService.ID_PREFIX + "PartUsage")
                .orElseThrow();
        relation.setRedefinedFeature(source);
        assertThat(this.getIntegrityDiagnostics(editingContext))
                .isEmpty();
        // Other semantic rules remain applicable; this test only establishes endpoint integrity.
        assertThat(relation.getRedefiningFeature())
                .isSameAs(local);
        assertThat(relation.getRedefinedFeature())
                .isSameAs(source);
    }

    private List<Diagnostic> getRedefinitionDiagnostics(IEditingContext editingContext, Redefinition relation) {
        return this.validationService.validate(editingContext).stream()
                .map(Diagnostic.class::cast)
                .filter(diagnostic -> diagnostic.getData().contains(relation))
                .toList();
    }

    private List<Diagnostic> getIntegrityDiagnostics(IEditingContext editingContext) {
        return this.validationService.validate(editingContext).stream()
                .map(Diagnostic.class::cast)
                .filter(diagnostic -> INTEGRITY_RULE.equals(diagnostic.getSource()))
                .toList();
    }
}
