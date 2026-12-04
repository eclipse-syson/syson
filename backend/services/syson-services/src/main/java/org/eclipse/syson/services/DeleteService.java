/*******************************************************************************
 * Copyright (c) 2023, 2026 Obeo.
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
package org.eclipse.syson.services;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.syson.services.helpers.DeletionPlan;
import org.eclipse.syson.sysml.Element;

/**
 * Deletion-related Java services used by SysON representations.
 *
 * @author arichard
 */
public class DeleteService {

    /**
     * Deletes the requested element and affected related elements using a {@link DeletionPlan}.
     *
     * @param element
     *            the non-null element requested for deletion
     * @return the requested element after deletion
     */
    public EObject deleteFromModel(Element element) {
        new DeletionPlan(element).execute();
        return element;
    }
}
