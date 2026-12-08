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

import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.web.application.undo.services.api.IUndoRedoIgnoreInputPredicate;
import org.springframework.stereotype.Service;

/**
 * Keeps the queries of the textual editor out of the undo history: reading or checking a document changes no model,
 * while recording the changes of the whole project for each of them, which the editor sends often, costs time and
 * memory.
 *
 * @author cbrun
 */
@Service
public class TextualViewUndoRedoIgnoreInputPredicate implements IUndoRedoIgnoreInputPredicate {

    @Override
    public boolean test(IInput input) {
        return input instanceof TextualViewContentInput || input instanceof TextualDraftInput;
    }
}
