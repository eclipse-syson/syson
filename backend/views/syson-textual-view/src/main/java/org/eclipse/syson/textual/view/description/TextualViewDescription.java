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
import org.eclipse.syson.util.SysONRepresentationDescriptionIdentifiers;

/**
 * Description of the SysON textual representation.
 *
 * @author gcoutable
 */
public class TextualViewDescription implements IRepresentationDescription {

    public static final String ID = SysONRepresentationDescriptionIdentifiers.TEXTUAL_VIEW_DESCRIPTION_ID;

    public static final String KIND = IRepresentation.KIND_PREFIX + "?type=TextualView";

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getLabel() {
        return "SysML v2 Text";
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Predicate<VariableManager> getCanCreatePredicate() {
        return variableManager -> variableManager.get(VariableManager.SELF, Resource.class)
                .filter(this::isEligible)
                .isPresent();
    }

    /**
     * Returns whether the document contains a SysML model that can be shown as text.
     *
     * @param document the document to inspect
     * @return whether the document contains a SysML model
     */
    public boolean isEligible(Resource document) {
        return document.getContents().stream().anyMatch(Element.class::isInstance);
    }
}
