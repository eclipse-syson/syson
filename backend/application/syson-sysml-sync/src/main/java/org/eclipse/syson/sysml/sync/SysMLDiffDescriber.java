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
package org.eclipse.syson.sysml.sync;

import java.util.Locale;
import java.util.Objects;

import org.eclipse.emf.compare.AttributeChange;
import org.eclipse.emf.compare.Diff;
import org.eclipse.emf.compare.Match;
import org.eclipse.emf.compare.ReferenceChange;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Relationship;

/**
 * Writes the sentences shown to users for EMF Compare differences on SysML models.
 * <p>
 * Users know their model through its text, so elements are named by their qualified name, and an anonymous
 * relationship is named after the element it owns or the element owning it, as it appears in the text.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLDiffDescriber {

    /**
     * Describes a difference as "{changed element}: {what changed}".
     *
     * @param diff
     *            the difference.
     * @return the description.
     */
    String describe(Diff diff) {
        String element = this.label(diff.getMatch());
        String change = diff.getKind().getName().toLowerCase(Locale.ROOT);
        if (diff instanceof AttributeChange attributeChange) {
            change = attributeChange.getAttribute().getName() + " set to '" + attributeChange.getValue() + "'";
        } else if (diff instanceof ReferenceChange referenceChange) {
            String value = this.label(referenceChange.getValue());
            String feature = referenceChange.getReference().getName();
            change = switch (diff.getKind()) {
                case ADD -> value + " added to " + feature;
                case DELETE -> value + " removed from " + feature;
                case MOVE -> value + " moved in " + feature;
                default -> feature + " set to " + value;
            };
        }
        return element + ": " + change;
    }

    /**
     * Names a model element as a reader of the SysML text would locate it.
     *
     * @param object
     *            the element, possibly {@code null}.
     * @return its label.
     */
    String label(EObject object) {
        String label = "nothing";
        if (object instanceof Relationship relationship && relationship.getOwnedRelatedElement().size() == 1) {
            label = relationship.eClass().getName() + " of " + this.label(relationship.getOwnedRelatedElement().get(0));
        } else if (object instanceof Element element && element.getDeclaredName() != null) {
            label = element.eClass().getName() + " " + Objects.requireNonNullElse(element.getQualifiedName(), element.getDeclaredName());
        } else if (object instanceof Element element && this.namedAncestor(element) != null) {
            label = element.eClass().getName() + " in " + this.label(this.namedAncestor(element));
        } else if (object != null) {
            label = object.eClass().getName();
        }
        return label;
    }

    /**
     * Finds the closest named element containing an anonymous one, which is where a reader finds it in the text.
     */
    private Element namedAncestor(Element element) {
        EObject container = element.eContainer();
        while (container != null && !(container instanceof Element named && named.getDeclaredName() != null)) {
            container = container.eContainer();
        }
        return (Element) container;
    }

    /**
     * Names a matched element after the version that best represents it: the current model's, else the draft's, else
     * the origin's.
     *
     * @param match
     *            the match of the element in the compared versions.
     * @return its label.
     */
    String label(Match match) {
        return this.label(this.representative(match));
    }

    private EObject representative(Match match) {
        EObject object = match.getLeft();
        if (object == null) {
            object = match.getRight();
        }
        if (object == null) {
            object = match.getOrigin();
        }
        return object;
    }
}
