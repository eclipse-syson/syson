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
package org.eclipse.syson.sysml.util;

import java.util.function.Supplier;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.resource.Resource;

/**
 * Runs derived SysON queries without materializing proxies or searching unindexed library resources.
 *
 * @author arichard
 */
public final class NonResolvingReads {

    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    /** Prevents instantiation. */
    private NonResolvingReads() {
    }

    /** Returns whether the current thread is evaluating a read-only query on stored objects. */
    public static boolean isActive() {
        return Boolean.TRUE.equals(ACTIVE.get());
    }

    /** Evaluates the supplied query, restoring the previous resolution policy even when it fails. */
    public static <T> T compute(Supplier<T> query) {
        if (isActive()) {
            return query.get();
        }
        ACTIVE.set(true);
        try {
            return query.get();
        } finally {
            ACTIVE.remove();
        }
    }

    /**
     * Returns the object that a proxy stands for when the document holding it is already loaded, else the given
     * object. A non-resolving query sees the proxies of references to other documents, and a proxy has no content: a
     * query reading members through it would find none. The reference holding the proxy is left unchanged.
     *
     * @param <T>
     *            the type of the referenced object
     * @param target
     *            the referenced object, possibly a proxy
     * @param referencing
     *            an object of the resource set where the proxy is looked up, such as the one holding the reference
     * @return the loaded object that the proxy stands for, else the target
     */
    @SuppressWarnings("unchecked")
    public static <T extends EObject> T loaded(T target, EObject referencing) {
        T result = target;
        Resource resource = null;
        if (referencing != null) {
            resource = referencing.eResource();
        }
        if (target != null && target.eIsProxy() && resource != null && resource.getResourceSet() != null) {
            URI uri = ((InternalEObject) target).eProxyURI();
            if (uri.isRelative() && resource.getURI() != null) {
                uri = uri.resolve(resource.getURI());
            }
            Resource loadedResource = resource.getResourceSet().getResource(uri.trimFragment(), false);
            if (loadedResource != null && uri.hasFragment()) {
                EObject found = loadedResource.getEObject(uri.fragment());
                if (found != null && !found.eIsProxy() && target.eClass().isInstance(found)) {
                    result = (T) found;
                }
            }
        }
        return result;
    }
}
