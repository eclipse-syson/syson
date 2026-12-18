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
package org.eclipse.syson.sysml.sync.compare;

import java.util.Objects;

import org.eclipse.emf.compare.match.DefaultEqualityHelperFactory;
import org.eclipse.emf.compare.utils.EqualityHelper;
import org.eclipse.emf.compare.utils.IEqualityHelper;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.syson.sysml.Element;

/**
 * Creates equality helpers that also take two SysML elements with the same identifier for the same element.
 * <p>
 * Elements outside the compared documents are not matched: EMF Compare tells whether two references lead to the same
 * such element by its URI. A draft linked against a snapshot of the model refers to the snapshot's copies of the other
 * documents and libraries, while the current model refers to its own: the copies have the same identifiers, but their
 * URIs can differ, for instance when the fragments are positions that changed in the current model.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLEqualityHelperFactory extends DefaultEqualityHelperFactory {

    @Override
    public IEqualityHelper createEqualityHelper() {
        return new EqualityHelper(EqualityHelper.createDefaultCache(this.getCacheBuilder())) {
            @Override
            protected boolean matchingURIs(EObject object1, EObject object2) {
                return super.matchingURIs(object1, object2) || SysMLEqualityHelperFactory.this.isSameElement(object1, object2);
            }
        };
    }

    /**
     * Tells whether two objects are versions of the same SysML element, having the same metaclass and identifier.
     *
     * @param object1 the first object
     * @param object2 the second object
     * @return whether the objects identify the same SysML element
     */
    private boolean isSameElement(EObject object1, EObject object2) {
        boolean same = false;
        if (object1 instanceof Element element1 && object2 instanceof Element element2 && element1.eClass() == element2.eClass()) {
            same = element1.getElementId() != null && Objects.equals(element1.getElementId(), element2.getElementId());
        }
        return same;
    }
}
