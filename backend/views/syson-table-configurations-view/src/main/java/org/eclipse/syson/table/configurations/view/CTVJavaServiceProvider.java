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
package org.eclipse.syson.table.configurations.view;

import java.util.Iterator;
import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.sirius.components.view.View;
import org.eclipse.sirius.components.view.emf.IJavaServiceProvider;
import org.eclipse.sirius.components.view.table.CellDescription;
import org.eclipse.syson.services.ContextualFeatureChainObjectService;
import org.eclipse.syson.services.UtilService;
import org.eclipse.syson.table.configurations.view.services.CTVMutationServices;
import org.eclipse.syson.table.configurations.view.services.CTVQueryServices;
import org.springframework.context.annotation.Configuration;

/**
 * Java service classes used by standalone configuration tables and forms embedding their cells.
 *
 * @author Jerome Gout
 */
@Configuration
public class CTVJavaServiceProvider implements IJavaServiceProvider {

    /**
     * Provides the Java services used by configurations tables.
     *
     * @param view
     *            the view whose cell descriptions are inspected
     * @return the configuration services for views containing a configuration expression cell, or an empty list
     */
    @Override
    public List<Class<?>> getServiceClasses(View view) {
        if (this.isConfigurationTableView(view)) {
            return List.of(CTVQueryServices.class, CTVMutationServices.class, UtilService.class, ContextualFeatureChainObjectService.class);
        }
        return List.of();
    }

    /**
     * Checks whether a view contains a standalone configuration table or an embedded configuration table widget.
     *
     * @param view
     *            the view whose cell descriptions are inspected
     * @return whether the view contains a configuration expression-cell description
     */
    private boolean isConfigurationTableView(View view) {
        // The shared expression-cell description identifies both standalone configuration tables and embedded widgets.
        // Detect it anywhere in the view so downstream forms receive the configuration services regardless of their name.
        Iterator<EObject> contents = view.eAllContents();
        while (contents.hasNext()) {
            if (contents.next() instanceof CellDescription cellDescription
                    && CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME.equals(cellDescription.getName())) {
                return true;
            }
        }
        return false;
    }
}
