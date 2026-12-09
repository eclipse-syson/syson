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
package org.eclipse.syson.services.messages;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.syson.services.DeleteService;
import org.eclipse.syson.services.api.IDeletionMessageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Verifies downstream catalog overrides, fallback messages and custom Java providers.
 *
 * @author Arthur Daussy
 */
class DeletionMessageServiceTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(DeletionMessageServiceConfiguration.class, DeletionMessageService.class, DeleteService.class)
            .withBean(IFeedbackMessageService.class, IFeedbackMessageService.NoOp::new);

    @Test
    @DisplayName("GIVEN a partial downstream catalog, WHEN resolving deletion messages, THEN custom text is used and missing keys fall back to SysON")
    void overrideCatalogWithDefaultFallback() {
        // GIVEN a UTF-8 catalog overriding only the parameter warning.
        this.contextRunner.withPropertyValues("syson.messages.deletion.basenames=messages/test-deletion", "spring.mvc.locale=fr").run(context -> {
            // WHEN the configured provider resolves both kinds of deletion message.
            IDeletionMessageService messages = context.getBean(IDeletionMessageService.class);
            String parameterMessage = messages.getParameterConfigurationClearedMessage("Child::a'b");
            String cycleMessage = messages.getDeletionCancelledByRedefinitionCycleMessage("model::b", "b -> c -> b");

            // THEN accents and literal quotes survive formatting, and the missing cycle key uses the bundled default.
            assertThat(parameterMessage).isEqualTo("Le paramètre 'Child::a'b' a été réinitialisé.");
            assertThat(cycleMessage).isEqualTo("Deletion of 'model::b' was cancelled because a redefinition cycle includes an element outside the deletion scope (redefining -> redefined): b -> c -> b. No model elements were deleted.");
        });
    }

    @Test
    @DisplayName("GIVEN a downstream Java provider, WHEN Spring selects deletion services, THEN the primary provider replaces the default")
    void replaceMessageProviderInJava() {
        // GIVEN an application contributing a primary provider alongside the default service.
        this.contextRunner.withUserConfiguration(CustomMessages.class).run(context -> {
            // WHEN the application resolves the shared deletion service and its message provider.
            DeleteService deletion = context.getBean(DeleteService.class);
            IDeletionMessageService messages = context.getBean(IDeletionMessageService.class);

            // THEN the service can be constructed and downstream text takes precedence over the bundled provider.
            assertThat(deletion).isNotNull();
            assertThat(messages.getParameterConfigurationClearedMessage("q")).isEqualTo("Reset q");
            assertThat(messages.getDeletionCancelledByRedefinitionCycleMessage("b", "b -> b")).isEqualTo("Keep b: b -> b");
        });
    }

    /**
     * Downstream application configuration replacing the default wording.
     */
    @Configuration(proxyBeanMethods = false)
    static class CustomMessages {
        @Bean
        @Primary
        IDeletionMessageService createCustomDeletionMessages() {
            return new IDeletionMessageService() {
                @Override
                public String getParameterConfigurationClearedMessage(String parameterQualifiedName) {
                    return "Reset " + parameterQualifiedName;
                }

                @Override
                public String getDeletionCancelledByRedefinitionCycleMessage(String elementLocation, String cyclePath) {
                    return "Keep " + elementLocation + ": " + cyclePath;
                }
            };
        }
    }
}
