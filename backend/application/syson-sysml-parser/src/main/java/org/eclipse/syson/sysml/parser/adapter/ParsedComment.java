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
package org.eclipse.syson.sysml.parser.adapter;

import org.antlr.v4.runtime.Token;
import org.eclipse.syson.sysml.parser.internal.SysMLLexer;

/**
 * A source comment that was parsed outside the SysML model.
 *
 * @param kind
 *            the comment form
 * @param text
 *            the exact source text, including delimiters
 */
public record ParsedComment(CommentKind kind, String text) {

    /**
     * Converts a lexer note token to a parsed comment.
     *
     * @param token
     *            a lexer token
     * @return the comment, or {@code null} if the token is not a note
     */
    public static ParsedComment fromNoteToken(Token token) {
        return switch (token.getType()) {
            case SysMLLexer.SL_NOTE -> new ParsedComment(CommentKind.LINE, token.getText().replaceFirst("\\R$", ""));
            case SysMLLexer.ML_NOTE -> new ParsedComment(CommentKind.BLOCK, token.getText());
            default -> null;
        };
    }

}
