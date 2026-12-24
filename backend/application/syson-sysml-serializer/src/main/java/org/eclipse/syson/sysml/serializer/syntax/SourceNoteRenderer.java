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
package org.eclipse.syson.sysml.serializer.syntax;

import java.util.List;

import org.eclipse.syson.sysml.parser.adapter.CommentKind;
import org.eclipse.syson.sysml.parser.adapter.ParsedComment;
import org.eclipse.syson.sysml.serializer.output.ITextOutput;
import org.eclipse.syson.sysml.serializer.tokens.SysMLTokens;

/**
 * Writes captured source notes independently of model comment rendering and name resolution.
 *
 * @author arichard
 */
public final class SourceNoteRenderer {

    /**
     * Writes parser notes after a token, preserving the boundary between line comments and following syntax.
     *
     * @param output the output receiving the notes
     * @param notes the source notes to replay
     */
    public void writeFollowingNotes(final ITextOutput output, final List<ParsedComment> notes) {
        if (!notes.isEmpty()) {
            output.space().raw(this.terminatedCommentText(notes));
        }
    }

    /**
     * Joins parser comments, terminating a final line comment so that it does not swallow following syntax.
     *
     * @param parsedComments the comments to join in source order
     * @return the concatenated comments with line-comment terminators preserved
     */
    public String terminatedCommentText(final List<ParsedComment> parsedComments) {
        final StringBuilder text = new StringBuilder();
        for (final ParsedComment comment : parsedComments) {
            text.append(comment.text());
            if (comment.kind() == CommentKind.LINE && !comment.text().endsWith(SysMLTokens.LINE_FEED)
                    && !comment.text().endsWith(SysMLTokens.CARRIAGE_RETURN)) {
                text.append(SysMLTokens.LINE_FEED);
            }
        }
        return text.toString();
    }
}
