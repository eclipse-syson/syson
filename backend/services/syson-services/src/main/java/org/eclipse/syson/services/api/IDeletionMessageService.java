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
package org.eclipse.syson.services.api;

/**
 * Provides user-facing messages for semantic deletion operations.
 *
 * @author Arthur Daussy
 */
public interface IDeletionMessageService {

    /**
     * Describes a parameter whose local configuration was cleared while its position was retained.
     *
     * @param parameterQualifiedName
     *            the parameter's printable qualified name before clearing
     * @return the user-facing warning text
     */
    String getParameterConfigurationClearedMessage(String parameterQualifiedName);

    /**
     * Describes a deletion cancelled because of a redefinition cycle with surviving features.
     *
     * @param elementLocation
     *            the selected element's document-qualified location
     * @param cyclePath
     *            the closed redefinition path through the surviving feature
     * @return the user-facing warning text
     */
    String getDeletionCancelledByRedefinitionCycleMessage(String elementLocation, String cyclePath);
}
