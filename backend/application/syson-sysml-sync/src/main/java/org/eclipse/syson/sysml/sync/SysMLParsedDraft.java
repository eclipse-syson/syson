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

import java.util.List;

import org.eclipse.syson.sysml.Namespace;

/**
 * The model imported from a document's text by a {@link ISysMLDraftParser}.
 *
 * @param root
 *            the root namespace of the imported document, or {@code null} if the text could not be imported.
 * @param blockingDiagnostics
 *            the diagnostics forbidding to merge the imported model, such as syntax errors, unresolved references or
 *            possible losses of information, whatever level the parser gave them.
 * @author cbrun
 */
public record SysMLParsedDraft(Namespace root, List<String> blockingDiagnostics) {

    /**
     * Keeps an immutable copy of the diagnostics.
     */
    public SysMLParsedDraft {
        blockingDiagnostics = List.copyOf(blockingDiagnostics);
    }
}
