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
package org.eclipse.syson.form.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.core.api.ILabelService;
import org.eclipse.syson.services.DeleteService;
import org.eclipse.syson.services.messages.DeletionMessageService;
import org.eclipse.syson.services.messages.DeletionMessageServiceConfiguration;
import org.eclipse.syson.sysml.AnalysisCaseDefinition;
import org.eclipse.syson.sysml.AnalysisCaseUsage;
import org.eclipse.syson.sysml.CalculationDefinition;
import org.eclipse.syson.sysml.CalculationUsage;
import org.eclipse.syson.sysml.ConcernDefinition;
import org.eclipse.syson.sysml.ConcernUsage;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.RenderingDefinition;
import org.eclipse.syson.sysml.RenderingUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.VerificationCaseDefinition;
import org.eclipse.syson.sysml.VerificationCaseUsage;
import org.eclipse.syson.sysml.ViewpointDefinition;
import org.eclipse.syson.sysml.ViewpointUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests the {@link FormMutationElementServiceTest}.
 *
 * @author gdaniel
 */
public class FormMutationElementServiceTest {

    private FormMutationElementService formMutationElementService;

    @BeforeEach
    public void setUp() {
        FormQueryElementService formQueryElementService = new FormQueryElementService(List.of(), element -> false, List.of(), new ILabelService.NoOp());
        this.formMutationElementService = new FormMutationElementService(new IFeedbackMessageService.NoOp(), formQueryElementService, this.createDeleteService(new IFeedbackMessageService.NoOp()));
    }

    @Test
    public void setPartUsageTypedByPartDefinition() {
        PartUsage partUsage = SysmlFactory.eINSTANCE.createPartUsage();
        PartDefinition partDefinition = SysmlFactory.eINSTANCE.createPartDefinition();

        this.formMutationElementService.handleFeatureTypingNewValue(partUsage, partDefinition);

        assertThat(partUsage.getPartDefinition()).containsExactly(partDefinition);
    }

    /**
     * Provides usage and definition types displayed by the Typed by widget.
     *
     * @return the usage and definition type pairs
     */
    private static Stream<Arguments> typedByTypes() {
        var sysml = SysmlPackage.eINSTANCE;
        return Stream.of(
                Arguments.of(sysml.getActionUsage(), sysml.getActionDefinition()),
                Arguments.of(sysml.getAttributeUsage(), sysml.getAttributeDefinition()),
                Arguments.of(sysml.getAllocationUsage(), sysml.getAllocationDefinition()),
                Arguments.of(sysml.getFlowUsage(), sysml.getFlowDefinition()),
                Arguments.of(sysml.getInterfaceUsage(), sysml.getInterfaceDefinition()),
                Arguments.of(sysml.getStateUsage(), sysml.getStateDefinition()),
                Arguments.of(sysml.getPartUsage(), sysml.getPartDefinition()));
    }

    /**
     * Checks that selecting a definition exposes it through the reference used to render the widget.
     *
     * @param usageType
     *            the selected usage type
     * @param definitionType
     *            the definition type selected in the widget
     */
    @ParameterizedTest
    @MethodSource("typedByTypes")
    public void selectedDefinitionIsDisplayed(EClass usageType, EClass definitionType) {
        var usage = (Usage) SysmlFactory.eINSTANCE.create(usageType);
        var definition = (Type) SysmlFactory.eINSTANCE.create(definitionType);
        var queryService = new FormQueryElementService(List.of(), element -> false, List.of(), new ILabelService.NoOp());
        var reference = queryService.getTypedByReference(usage);

        this.formMutationElementService.handleFeatureTypingNewValue(usage, definition);

        assertThat((List<?>) usage.eGet(reference)).isEqualTo(List.of(definition));
        assertThat(usage.eIsSet(reference)).isTrue();
    }

    @Test
    public void setAnalysisCaseUsageTypedByAnalysisCaseDefinition() {
        AnalysisCaseUsage analysisCaseUsage = SysmlFactory.eINSTANCE.createAnalysisCaseUsage();
        AnalysisCaseDefinition analysisCaseDefinition = SysmlFactory.eINSTANCE.createAnalysisCaseDefinition();

        this.formMutationElementService.handleFeatureTypingNewValue(analysisCaseUsage, analysisCaseDefinition);

        assertThat(analysisCaseUsage.getAnalysisCaseDefinition()).isSameAs(analysisCaseDefinition);
        assertThat(analysisCaseUsage.eIsSet(SysmlPackage.eINSTANCE.getAnalysisCaseUsage_AnalysisCaseDefinition())).isTrue();
    }

    @Test
    public void setCalculationUsageTypedByCalculationDefinition() {
        CalculationUsage calculationUsage = SysmlFactory.eINSTANCE.createCalculationUsage();
        CalculationDefinition calculationDefinition = SysmlFactory.eINSTANCE.createCalculationDefinition();

        this.formMutationElementService.handleFeatureTypingNewValue(calculationUsage, calculationDefinition);

        assertThat(calculationUsage.getCalculationDefinition()).isSameAs(calculationDefinition);
        assertThat(calculationUsage.eIsSet(SysmlPackage.eINSTANCE.getCalculationUsage_CalculationDefinition())).isTrue();
    }

    @Test
    public void setConcernUsageTypedByConcernDefinition() {
        ConcernUsage concernUsage = SysmlFactory.eINSTANCE.createConcernUsage();
        ConcernDefinition concernDefinition = SysmlFactory.eINSTANCE.createConcernDefinition();

        this.formMutationElementService.handleFeatureTypingNewValue(concernUsage, concernDefinition);

        assertThat(concernUsage.getConcernDefinition()).isSameAs(concernDefinition);
        assertThat(concernUsage.eIsSet(SysmlPackage.eINSTANCE.getConcernUsage_ConcernDefinition())).isTrue();
    }

    @Test
    public void setRenderingUsageTypedByRenderingDefinition() {
        RenderingUsage renderingUsage = SysmlFactory.eINSTANCE.createRenderingUsage();
        RenderingDefinition renderingDefinition = SysmlFactory.eINSTANCE.createRenderingDefinition();

        this.formMutationElementService.handleFeatureTypingNewValue(renderingUsage, renderingDefinition);

        assertThat(renderingUsage.getRenderingDefinition()).isSameAs(renderingDefinition);
        assertThat(renderingUsage.eIsSet(SysmlPackage.eINSTANCE.getRenderingUsage_RenderingDefinition())).isTrue();
    }

    @Test
    public void setVerificationCaseUsageTypedByVerificationCaseDefinition() {
        VerificationCaseUsage verificationCaseUsage = SysmlFactory.eINSTANCE.createVerificationCaseUsage();
        VerificationCaseDefinition verificationCaseDefinition = SysmlFactory.eINSTANCE.createVerificationCaseDefinition();

        this.formMutationElementService.handleFeatureTypingNewValue(verificationCaseUsage, verificationCaseDefinition);

        assertThat(verificationCaseUsage.getVerificationCaseDefinition()).isSameAs(verificationCaseDefinition);
        assertThat(verificationCaseUsage.eIsSet(SysmlPackage.eINSTANCE.getVerificationCaseUsage_VerificationCaseDefinition())).isTrue();
    }

    @Test
    public void setViewpointUsageTypedByViewpointDefinition() {
        ViewpointUsage viewpointUsage = SysmlFactory.eINSTANCE.createViewpointUsage();
        ViewpointDefinition viewpointDefinition = SysmlFactory.eINSTANCE.createViewpointDefinition();

        this.formMutationElementService.handleFeatureTypingNewValue(viewpointUsage, viewpointDefinition);

        assertThat(viewpointUsage.getViewpointDefinition()).isSameAs(viewpointDefinition);
        assertThat(viewpointUsage.eIsSet(SysmlPackage.eINSTANCE.getViewpointUsage_ViewpointDefinition())).isTrue();
    }

    @Test
    public void rejectPartUsageAsPartUsageTypedByValue() {
        PartUsage partUsage = SysmlFactory.eINSTANCE.createPartUsage();
        PartUsage droppedPartUsage = SysmlFactory.eINSTANCE.createPartUsage();

        this.formMutationElementService.handleFeatureTypingNewValue(partUsage, droppedPartUsage);

        assertThat(partUsage.getOwnedRelationship()).isEmpty();
    }

    private DeleteService createDeleteService(IFeedbackMessageService feedbackService) {
        DeletionMessageServiceConfiguration configuration = new DeletionMessageServiceConfiguration();
        DeletionMessageService messages = new DeletionMessageService(configuration.createDeletionMessageSourceAccessor(new String[0], Locale.ENGLISH));
        return new DeleteService(feedbackService, messages);
    }

}
