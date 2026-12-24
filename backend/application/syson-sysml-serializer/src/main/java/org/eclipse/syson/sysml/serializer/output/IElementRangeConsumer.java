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
package org.eclipse.syson.sysml.serializer.output;

/**
 * Receives the half-open UTF-16 range of a serialized model element.
 *
 * @param <E> the element type
 * @author cbrun
 */
@FunctionalInterface
public interface IElementRangeConsumer<E> {

    void accept(E element, int startOffset, int endOffset);
}
