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
package org.eclipse.syson.textual.view.description;

import java.util.function.Predicate;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.representations.IRepresentation;
import org.eclipse.sirius.components.representations.IRepresentationDescription;
import org.eclipse.sirius.components.representations.VariableManager;
import org.eclipse.syson.sysml.Element;

/**
 * Description of the SysON textual representation.
 *
 * @author gcoutable
 */
public class TextualViewDescription implements IRepresentationDescription {

    public static final String ID = "syson-textual-view";

    public static final String KIND = IRepresentation.KIND_PREFIX + "?type=TextualView";

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getLabel() {
        return "SysML v2 Text (Experimental)";
    }

    @Override
    public Predicate<VariableManager> getCanCreatePredicate() {
        return variableManager -> variableManager.get(VariableManager.SELF, Resource.class)
                .filter(resource -> resource.getContents().stream().anyMatch(Element.class::isInstance))
                .isPresent();
    }
}
