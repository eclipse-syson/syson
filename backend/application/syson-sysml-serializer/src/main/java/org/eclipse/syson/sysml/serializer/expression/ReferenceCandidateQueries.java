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
package org.eclipse.syson.sysml.serializer.expression;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.syson.sysml.serializer.output.ITextOutput;
import org.eclipse.syson.sysml.serializer.references.ReferenceNameMatcher;
import org.eclipse.syson.sysml.serializer.tokens.SysMLTokens;

/**
 * Interprets reference candidates without requiring a serialization context or expression renderer.
 *
 * @author arichard
 */
public final class ReferenceCandidateQueries {

    private final ReferenceNameMatcher referenceNameMatcherHelper = new ReferenceNameMatcher();

    private final ReferenceTextScanner referenceTextScannerHelper = new ReferenceTextScanner();

    /**
     * Splits a reference spelling on {@code ::} and {@code .} outside quotes into an immutable segment list, binding
     * only the final segment to the target. Separators are not part of the segments.
     *
     * @param text
     *            the reference spelling, or {@code null} for an empty list
     * @param target
     *            the target of the last segment, or {@code null}
     * @return one reference per segment
     */
    public List<ITextOutput.Reference> atomicReferences(final String text,
            final EObject target) {
        final List<String> segments = this.referenceTextScannerHelper.referenceSegments(text);
        final List<ITextOutput.Reference> references = new ArrayList<>();
        for (int index = 0; index < segments.size(); index++) {
            EObject segmentTarget = null;
            if (index == segments.size() - 1) {
                segmentTarget = target;
            }
            references.add(new ITextOutput.Reference(segments.get(index),
                    segmentTarget));
        }
        return List.copyOf(references);
    }

    /**
     * Gives an unresolved quoted candidate a target only when every resolved candidate with the same unquoted
     * spelling agrees on its identity. An ambiguous spelling remains unresolved.
     *
     * @param candidates
     *            the candidate references
     * @return the candidates in the same order
     */
    public List<ITextOutput.Reference> resolveQuotedTargets(
            final List<ITextOutput.Reference> candidates) {
        final Map<String, EObject> targetsByName = new HashMap<>();
        for (final ITextOutput.Reference candidate : candidates) {
            if (candidate.target() != null) {
                final String name = this.referenceNameMatcherHelper.normalized(candidate.name());
                if (!targetsByName.containsKey(name)) {
                    targetsByName.put(name, candidate.target());
                } else if (targetsByName.get(name) != candidate.target()) {
                    targetsByName.put(name, null);
                }
            }
        }
        return candidates.stream().map(candidate -> {
            if (candidate.target() != null || !this.isQuoted(candidate.name())) {
                return candidate;
            }
            final EObject target = targetsByName.get(
                    this.referenceNameMatcherHelper.normalized(candidate.name()));
            ITextOutput.Reference resolved = candidate;
            if (target != null) {
                resolved = new ITextOutput.Reference(candidate.name(), target);
            }
            return resolved;
        }).toList();
    }

    /**
     * Checks whether a candidate is an unrestricted name enclosed in apostrophes.
     *
     * @param name the candidate spelling
     * @return whether the name is quoted
     */
    private boolean isQuoted(final String name) {
        return name.length() > 1
                && name.startsWith(SysMLTokens.UNRESTRICTED_NAME_DELIMITER)
                && name.endsWith(SysMLTokens.UNRESTRICTED_NAME_DELIMITER);
    }
}
