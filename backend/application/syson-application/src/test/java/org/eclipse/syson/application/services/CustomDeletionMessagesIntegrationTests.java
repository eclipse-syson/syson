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
import org.eclipse.sirius.components.core.api.IEditingContextSearchService;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.web.application.document.services.LoadingReport;
import org.eclipse.sirius.web.application.document.services.api.ExternalResourceLoadingResult;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.services.api.IDeletionMessageService;
import org.eclipse.syson.services.messages.DeletionMessageService;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.upload.SysMLExternalResourceLoaderService;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.support.MessageSourceAccessor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Verifies downstream deletion message configuration through the application's edit service.
 *
 * @author Arthur Daussy
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(CustomDeletionMessagesIntegrationTests.DownstreamMessages.class)
public class CustomDeletionMessagesIntegrationTests extends AbstractIntegrationTests {

    @Autowired
    private IEditingContextSearchService editingContextSearchService;

    @Autowired
    private SysMLExternalResourceLoaderService resourceLoader;

    @Autowired
    private SysMLv2EditService editService;

    @Autowired
    private IFeedbackMessageService feedbackMessageService;

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a downstream message provider, WHEN an intermediate parameter is cleared through the edit service, THEN the custom warning identifies the retained parameter")
    public void clearParameterWithDownstreamWarning() {
        // GIVEN this SysML signature, whose local inputs implicitly redefine the parent inputs by position.
        String model = """
                package CustomMessages {
                    action def Parent {
                        in ref p1;
                        in ref p2;
                    }
                    action def Child :> Parent {
                        in ref localFirst = 42;
                        in ref localLast;
                    }
                }
                """;
        IEMFEditingContext context = (IEMFEditingContext) this.editingContextSearchService
                .findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID).orElseThrow();
        ExternalResourceLoadingResult imported = this.resourceLoader.getResource(new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)),
                URI.createURI("upload:/custom-messages.sysml"), context.getDomain().getResourceSet(), false).orElseThrow();
        assertThat(((LoadingReport) imported.loadingReport()).content()).isEmpty();
        Feature localFirst = EMFUtils.allContainedObjectOfType(imported.resource(), Feature.class)
                .filter(feature -> "localFirst".equals(feature.getDeclaredName())).findFirst().orElseThrow();
        RequestAttributes previousRequest = RequestContextHolder.getRequestAttributes();
        ServletRequestAttributes request = new ServletRequestAttributes(new MockHttpServletRequest());
        RequestContextHolder.setRequestAttributes(request);
        try {
            // WHEN the application's edit service clears the first local parameter.
            this.editService.delete(localFirst);

            // THEN behavior is preserved and the request receives the downstream text with the original qualified name.
            assertThat(localFirst.eResource()).isSameAs(imported.resource());
            assertThat(localFirst.getDeclaredName()).isNull();
            assertThat(localFirst.getOwningType().getOwnedFeature()).hasSize(2).first().isSameAs(localFirst);
            assertThat(this.feedbackMessageService.getFeedbackMessages()).singleElement().satisfies(message -> {
                assertThat(message.level()).isEqualTo(MessageLevel.WARNING);
                assertThat(message.body()).isEqualTo("Le paramètre CustomMessages::Child::localFirst a été réinitialisé.");
            });
        } finally {
            RequestContextHolder.setRequestAttributes(previousRequest);
            request.requestCompleted();
        }
    }

    /**
     * Supplies the downstream wording through the explicit import, outside component scanning.
     */
    static class DownstreamMessages {

        @Bean
        @Primary
        IDeletionMessageService downstreamDeletionMessages(@Qualifier("deletionMessageSourceAccessor") MessageSourceAccessor messageSourceAccessor) {
            return new DeletionMessageService(messageSourceAccessor) {
                @Override
                public String getParameterConfigurationClearedMessage(String parameterQualifiedName) {
                    return "Le paramètre " + parameterQualifiedName + " a été réinitialisé.";
                }
            };
        }
    }
}
