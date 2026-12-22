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

import org.eclipse.syson.services.api.IDeletionMessageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Verifies the bundled deletion messages and the English fallback.
 *
 * @author Arthur Daussy
 */
class DeletionMessageServiceTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(DeletionMessageServiceConfiguration.class, DeletionMessageService.class);

    @Test
    @DisplayName("GIVEN an application locale without a translation, WHEN resolving deletion warnings, THEN the English text includes the model locations")
    void resolveEnglishMessagesForUntranslatedLocale() {
        // GIVEN a locale for which the bundled catalog has no translation.
        this.contextRunner.withPropertyValues("spring.mvc.locale=fr").run(context -> {
            // WHEN the default provider resolves both kinds of deletion message.
            IDeletionMessageService messages = context.getBean(IDeletionMessageService.class);
            String parameterMessage = messages.getParameterConfigurationClearedMessage("Child::a'b");
            String cycleMessage = messages.getDeletionCancelledByRedefinitionCycleMessage("model::b", "b -> c -> b");

            // THEN the English defaults retain the qualified parameter name and the full cycle path.
            assertThat(parameterMessage).isEqualTo("Parameter 'Child::a'b' could not be deleted because it would shift a later redefined parameter in the signature. Its local configuration was cleared.");
            assertThat(cycleMessage).isEqualTo("Deletion of 'model::b' was cancelled because a redefinition cycle includes an element outside the deletion scope (redefining -> redefined): b -> c -> b. No model elements were deleted.");
        });
    }
}
