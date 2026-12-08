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
package org.eclipse.syson.application.controllers.diagrams.general.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.core.api.IEditingContextSearchService;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.web.application.document.services.LoadingReport;
import org.eclipse.sirius.web.application.document.services.api.ExternalResourceLoadingResult;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.diagram.services.DiagramMutationToolService;
import org.eclipse.syson.diagram.services.DiagramQueryLabelService;
import org.eclipse.syson.sysml.AcceptActionUsage;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.ParameterMembership;
import org.eclipse.syson.sysml.PortUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.metamodel.helper.LabelConstants;
import org.eclipse.syson.sysml.upload.SysMLExternalResourceLoaderService;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Checks receiver selection on accept actions with redefined parameters.
 *
 * @author Arthur Daussy
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class AcceptActionReceiverTests extends AbstractIntegrationTests {

    @Autowired
    private IEditingContextSearchService editingContextSearchService;

    @Autowired
    private SysMLExternalResourceLoaderService resourceLoader;

    @Autowired
    private DiagramMutationToolService toolService;

    @Autowired
    private DiagramQueryLabelService labelService;

    private RequestAttributes previousRequest;

    private ServletRequestAttributes request;

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a redefined receiver before another parameter, WHEN selecting a port and then changing it, THEN the receiver stays in its slot and resolves the selected port")
    public void updateRedefinedReceiverInPlace() {
        // GIVEN the review model, with a second port q to exercise changing an existing receiver value.
        String model = """
                package ReceiverSelection {
                    item def Signal;
                    part device {
                        port p;
                        port q;
                        action workflow {
                            action base {
                                in ref payload : Signal;
                                in ref receiver;
                                in ref extra;
                            }
                            action receive :>> ReceiverSelection::device::workflow::base accept payload : Signal {
                                in ref receiver redefines base::receiver;
                                in ref extra redefines base::extra;
                            }
                        }
                    }
                }
                """;
        IEMFEditingContext editingContext = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        ExternalResourceLoadingResult imported = this.resourceLoader.getResource(new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)),
                URI.createURI("upload:/receiver-selection.sysml"), editingContext.getDomain().getResourceSet(), false).orElseThrow();
        assertThat(((LoadingReport) imported.loadingReport()).content()).isEmpty();
        Resource resource = imported.resource();
        AcceptActionUsage receive = EMFUtils.allContainedObjectOfType(resource, AcceptActionUsage.class)
                .findFirst()
                .orElseThrow();
        PortUsage p = EMFUtils.allContainedObjectOfType(resource, PortUsage.class)
                .filter(port -> "p".equals(port.getDeclaredName()))
                .findFirst()
                .orElseThrow();
        PortUsage q = EMFUtils.allContainedObjectOfType(resource, PortUsage.class)
                .filter(port -> "q".equals(port.getDeclaredName()))
                .findFirst()
                .orElseThrow();
        Feature receiver = receive.getOwnedFeature().stream()
                .filter(feature -> "receiver".equals(feature.getDeclaredName()))
                .findFirst()
                .orElseThrow();
        Feature extra = receive.getOwnedFeature().stream()
                .filter(feature -> "extra".equals(feature.getDeclaredName()))
                .findFirst()
                .orElseThrow();
        // The body declaration imports as a regular feature membership. Move the same receiver into the tool's
        // second ParameterMembership, immediately after the payload; keep its explicit redefinition and unset value.
        FeatureMembership originalMembership = receiver.getOwningFeatureMembership();
        ParameterMembership receiverMembership = SysmlFactory.eINSTANCE.createParameterMembership();
        receiverMembership.getOwnedRelatedElement().add(receiver);
        receive.getOwnedRelationship().remove(originalMembership);
        int payloadIndex = receive.getOwnedRelationship().indexOf(receive.getPayloadParameter().getOwningFeatureMembership());
        receive.getOwnedRelationship().add(payloadIndex + 1, receiverMembership);
        List<Feature> parameters = List.copyOf(receive.getOwnedFeature());
        List<Redefinition> receiverRedefinitions = receiver.getOwnedRelationship().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .toList();
        List<Redefinition> extraRedefinitions = extra.getOwnedRelationship().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .toList();
        assertThat(receiverRedefinitions).hasSize(1);
        assertThat(receive.getReceiverArgument()).isNull();

        // WHEN New Port as Receiver selects p, semantic deletion must not clear the existing parameter and append a second one.
        this.toolService.createAcceptActionReceiver(receive, p);

        // THEN the same receiver and membership resolve p, with the original name, order and explicit mappings intact.
        assertThat(receiverMembership.getOwnedRelatedElement()).containsExactly(receiver);
        assertThat(receive.getOwnedFeature()).containsExactlyElementsOf(parameters);
        assertThat(receiver.getDeclaredName()).isEqualTo("receiver");
        assertThat(receiver.getOwnedRelationship()).containsAll(receiverRedefinitions);
        assertThat(extra.getOwnedRelationship()).containsExactlyElementsOf(extraRedefinitions);
        assertThat(receive.getReceiverArgument()).isInstanceOf(FeatureReferenceExpression.class);
        assertThat(((FeatureReferenceExpression) receive.getReceiverArgument()).getReferent()).isSameAs(p);
        assertThat(this.labelService.getContainerLabel(receive)).contains(LabelConstants.OPEN_QUOTE + "via" + LabelConstants.CLOSE_QUOTE + " p");
        FeatureValue previousValue = receiver.getOwnedRelationship().stream()
                .filter(FeatureValue.class::isInstance)
                .map(FeatureValue.class::cast)
                .findFirst()
                .orElseThrow();

        // WHEN selecting q after a value exists, replace that value without replacing the receiver parameter.
        this.toolService.createAcceptActionReceiver(receive, q);

        // THEN q is effective, the obsolete value is detached, and no duplicate parameter or value remains.
        assertThat(receiverMembership.getOwnedRelatedElement()).containsExactly(receiver);
        assertThat(receive.getOwnedFeature()).containsExactlyElementsOf(parameters);
        assertThat(receiver.getOwnedRelationship()).containsAll(receiverRedefinitions);
        assertThat(extra.getOwnedRelationship()).containsExactlyElementsOf(extraRedefinitions);
        assertThat(receiver.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance)).hasSize(1);
        assertThat(previousValue.eContainer()).isNull();
        assertThat(receive.getReceiverArgument()).isInstanceOf(FeatureReferenceExpression.class);
        assertThat(((FeatureReferenceExpression) receive.getReceiverArgument()).getReferent()).isSameAs(q);
        assertThat(this.labelService.getContainerLabel(receive)).contains(LabelConstants.OPEN_QUOTE + "via" + LabelConstants.CLOSE_QUOTE + " q");
    }

    @BeforeEach
    void setUpRequest() {
        this.previousRequest = RequestContextHolder.getRequestAttributes();
        this.request = new ServletRequestAttributes(new MockHttpServletRequest());
        RequestContextHolder.setRequestAttributes(this.request);
    }

    @AfterEach
    void restoreRequest() {
        this.request.requestCompleted();
        RequestContextHolder.setRequestAttributes(this.previousRequest);
    }
}
