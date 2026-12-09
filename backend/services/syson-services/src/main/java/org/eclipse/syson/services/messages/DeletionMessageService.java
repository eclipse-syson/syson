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

import java.util.Objects;

import org.eclipse.syson.services.api.IDeletionMessageService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.support.MessageSourceAccessor;
import org.springframework.stereotype.Service;

/**
 * Resolves semantic deletion messages from the application's deletion message catalogs.
 *
 * @author Arthur Daussy
 */
@Service
public class DeletionMessageService implements IDeletionMessageService {

    private final MessageSourceAccessor messageSourceAccessor;

    /**
     * Creates the default deletion message provider.
     *
     * @param messageSourceAccessor
     *            the non-null accessor resolving overrides and default messages
     */
    public DeletionMessageService(@Qualifier("deletionMessageSourceAccessor") MessageSourceAccessor messageSourceAccessor) {
        this.messageSourceAccessor = Objects.requireNonNull(messageSourceAccessor);
    }

    @Override
    public String getParameterConfigurationClearedMessage(String parameterQualifiedName) {
        return this.messageSourceAccessor.getMessage("PARAMETER_CONFIGURATION_CLEARED", new Object[] { parameterQualifiedName });
    }

    @Override
    public String getDeletionCancelledByRedefinitionCycleMessage(String elementLocation, String cyclePath) {
        return this.messageSourceAccessor.getMessage("DELETION_CANCELLED_BY_REDEFINITION_CYCLE", new Object[] { elementLocation, cyclePath });
    }
}
