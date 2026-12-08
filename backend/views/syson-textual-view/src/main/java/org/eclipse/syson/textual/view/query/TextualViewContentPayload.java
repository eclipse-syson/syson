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
package org.eclipse.syson.textual.view.query;

import java.util.List;
import java.util.UUID;

import org.eclipse.sirius.components.core.api.IPayload;

/**
 * Serialized document displayed by a textual view. Syntax errors in the text are serializer defects: they prevent
 * editing the document as text, since SysON cannot read its text back.
 *
 * @author cbrun
 */
public record TextualViewContentPayload(UUID id, String documentId, String revision, String snapshotId, boolean readOnly, String text, List<ElementRange> elementRanges,
        List<String> syntaxErrors, TextualProjectRevision project, List<String> dependencyIds) implements IPayload {

    /** Half-open UTF-16 range in the returned text for an explorer element. */
    public record ElementRange(String elementId, int start, int end) {
    }
}
