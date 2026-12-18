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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.syson.sysml.serializer.IHtmlReferenceLinkResolver;
import org.eclipse.syson.sysml.serializer.output.ElementTrace.ElementRange;
import org.eclipse.syson.sysml.serializer.tokens.AtomicTokenScanner;
import org.eclipse.syson.sysml.serializer.tokens.ReferenceNameSyntax;
import org.eclipse.syson.sysml.serializer.tokens.SysMLTokens;
import org.omg.sysml.lang.sysml.Element;

/**
 * {@link ITextOutput} producing a standalone, syntax-highlighted HTML document.
 *
 * <p>
 * Plain SysML emission is delegated to {@link StringTextOutput}, so marks and trace offsets always refer to the
 * unescaped SysML text rather than to the HTML representation.
 * </p>
 *
 * @author <a href="mailto:cedric.brun@obeo.fr">Cedric Brun</a>
 */
public final class HtmlTextOutput implements ITextOutput {

    private static final char ASCII_LIMIT = 128;

    private static final char FRAGMENT_END = '"';

    private final AtomicTokenScanner atomicTokenScannerHelper = new AtomicTokenScanner();

    private final ReferenceNameSyntax referenceNameSyntaxHelper = new ReferenceNameSyntax();

    private final SysMLHtmlDocumentRenderer sysMLHtmlDocumentRendererHelper = new SysMLHtmlDocumentRenderer();

    private final ElementTrace trace = new ElementTrace();

    private final List<ReferenceRange> referenceRanges = new ArrayList<>();

    private final StringTextOutput textOutput;

    private final IHtmlReferenceLinkResolver linkResolver;

    private final FormattingOptions formatting;

    private final Map<String, Fragment> fragments = new HashMap<>();

    private String fragmentPrefix;

    /**
     * Creates an HTML output whose references are highlighted but not linked.
     *
     * @param formatting
     *            the formatting of the underlying SysML text
     */
    public HtmlTextOutput(final FormattingOptions formatting) {
        this(formatting, null);
    }

    /**
     * Creates an HTML output whose reference targets may become hyperlinks.
     *
     * @param formatting
     *            the formatting of the underlying SysML text
     * @param linkResolver
     *            the resolver of reference hyperlinks, or {@code null} for no links
     */
    public HtmlTextOutput(final FormattingOptions formatting, final IHtmlReferenceLinkResolver linkResolver) {
        this.linkResolver = linkResolver;
        this.formatting = formatting;
        this.textOutput = new StringTextOutput(formatting, this.trace, (target, startOffset, endOffset) -> this.referenceRanges
                .add(new ReferenceRange(target, startOffset, endOffset)));
    }

    /**
     * Buffers an expression body with its ranges and returns an opaque slot for string-based expression composition.
     * Each slot is expanded only when emitted, after the enclosing expression has added its delimiters and spaces.
     *
     * @param render
     *            writes the body to a separate output using the same formatting
     * @return the slot, or empty text when the body emitted nothing
     */
    public String bufferFragment(final Consumer<ITextOutput> render) {
        final HtmlTextOutput buffer = new HtmlTextOutput(this.formatting);
        render.accept(buffer);
        final String text = buffer.textOutput.content();
        if (text.isEmpty()) {
            return "";
        }
        if (this.fragmentPrefix == null) {
            // The quotes keep the reference scanner from matching inside the slot.
            this.fragmentPrefix = "\"\uE000" + UUID.randomUUID() + ":";
        }
        final String slot = this.fragmentPrefix + this.fragments.size() + FRAGMENT_END;
        this.fragments.put(slot, new Fragment(text, buffer.trace.ranges(), List.copyOf(buffer.referenceRanges)));
        return slot;
    }

    @Override
    public ITextOutput beginElement(final Element element) {
        this.textOutput.beginElement(element);
        return this;
    }

    @Override
    public ITextOutput endElement(final Element element) {
        this.textOutput.endElement(element);
        return this;
    }

    @Override
    public ITextOutput token(final String token) {
        this.writeText(token, this.textOutput::token);
        return this;
    }

    @Override
    public ITextOutput referenceName(final String name, final EObject target) {
        if (this.fragmentStart(name, 0) >= 0) {
            this.token(name);
        } else {
            this.textOutput.referenceName(name, target);
        }
        return this;
    }

    /**
     * Splits composite text such as an expression into plain tokens and reference names, so each occurrence becomes
     * its own highlighted range. Occurrences are matched in order; one that cannot be found in the remaining text is
     * skipped and stays plain text.
     */
    @Override
    public ITextOutput referenceText(final String text, final List<Reference> references) {
        int nextTextOffset = 0;
        for (final Reference reference : references) {
            final ReferenceMatch match = this.findReferenceOrLeafMatch(text, reference.name(), nextTextOffset);
            final int start = match.startOffset();
            if (start >= 0) {
                final int end = start + match.matchedText().length();
                if (start > nextTextOffset) {
                    this.token(text.substring(nextTextOffset, start));
                }
                this.referenceName(text.substring(start, end), reference.target());
                nextTextOffset = end;
            }
        }
        if (nextTextOffset < text.length()) {
            this.token(text.substring(nextTextOffset));
        }
        return this;
    }

    @Override
    public ITextOutput space() {
        this.textOutput.space();
        return this;
    }

    @Override
    public ITextOutput newline() {
        this.textOutput.newline();
        return this;
    }

    @Override
    public ITextOutput beginBlock() {
        this.textOutput.beginBlock();
        return this;
    }

    @Override
    public ITextOutput endBlock() {
        this.textOutput.endBlock();
        return this;
    }

    @Override
    public ITextOutput raw(final String text) {
        this.writeText(text, this.textOutput::raw);
        return this;
    }

    private int fragmentStart(final String text, final int offset) {
        if (this.fragmentPrefix == null || text == null) {
            return -1;
        }
        return text.indexOf(this.fragmentPrefix, offset);
    }

    private void writeText(final String text, final Consumer<String> append) {
        final int firstSlot = this.fragmentStart(text, 0);
        if (firstSlot < 0) {
            append.accept(text);
            return;
        }
        final StringBuilder expanded = new StringBuilder(text.length());
        final List<FragmentInsertion> insertions = new ArrayList<>();
        int nextTextOffset = 0;
        int start = firstSlot;
        while (start >= 0) {
            final int markerEnd = text.indexOf(FRAGMENT_END, start + this.fragmentPrefix.length());
            if (markerEnd < 0) {
                break;
            }
            final int end = markerEnd + 1;
            final Fragment fragment = this.fragments.get(text.substring(start, end));
            if (fragment != null) {
                expanded.append(text, nextTextOffset, start);
                insertions.add(new FragmentInsertion(fragment, expanded.length()));
                expanded.append(fragment.text());
                nextTextOffset = end;
            }
            start = this.fragmentStart(text, end);
        }
        expanded.append(text, nextTextOffset, text.length());
        append.accept(expanded.toString());
        final int textStart = this.textOutput.mark() - expanded.length();
        for (final FragmentInsertion insertion : insertions) {
            this.appendRanges(insertion.fragment(), textStart + insertion.offset());
        }
    }

    private void appendRanges(final Fragment fragment, final int offset) {
        this.trace.appendRanges(fragment.elements(), offset);
        for (final ReferenceRange reference : fragment.references()) {
            this.referenceRanges.add(new ReferenceRange(reference.target(),
                    offset + reference.startOffset(), offset + reference.endOffset()));
        }
    }

    @Override
    public int mark() {
        return this.textOutput.mark();
    }

    @Override
    public boolean changedSince(final int mark) {
        return this.textOutput.changedSince(mark);
    }

    @Override
    public ITextOutput ensureTrailingNewlineIfChanged(final int mark) {
        this.textOutput.ensureTrailingNewlineIfChanged(mark);
        return this;
    }

    @Override
    public String content() {
        return this.sysMLHtmlDocumentRendererHelper.render(this.textOutput.content(),
                this.trace.ranges(), this.referenceRanges, this.linkResolver);
    }

    /**
     * Searches forward for the full spelling first, then its leaf. Both are matched on whole tokens (see
     * {@link #tokenIndexOf(String, String, int)}), so a name never binds to string-literal content or to part of a
     * longer name.
     */
    private ReferenceMatch findReferenceOrLeafMatch(final String text, final String name, final int searchOffset) {
        if (name == null || name.isBlank()) {
            return new ReferenceMatch(-1, "");
        }
        final int start = this.tokenIndexOf(text, name, searchOffset);
        ReferenceMatch match = new ReferenceMatch(start, name);
        if (start < 0) {
            final String leaf = this.referenceLeaf(name);
            match = new ReferenceMatch(this.tokenIndexOf(text, leaf, searchOffset), leaf);
        }
        return match;
    }

    /**
     * Returns the first offset, at or after {@code searchOffset}, where {@code name} starts at a lexical token start
     * and does not continue into an adjacent identifier character. String literals ({@code STRING_VALUE}) and
     * unrestricted names ({@code UNRESTRICTED_NAME}) are stepped over as single tokens, so their content is never
     * matched. {@code searchOffset} must be a token boundary.
     *
     * @return the match offset, or {@code -1} when there is none
     */
    private int tokenIndexOf(final String text, final String name, final int searchOffset) {
        int index = searchOffset;
        while (index < text.length()) {
            if (text.startsWith(name, index) && !this.continuesIdentifier(text, name, index)) {
                return index;
            }
            index = this.nextTokenStart(text, index);
        }
        return -1;
    }

    /** Tells whether a match of {@code name} at {@code start} would cut an identifier or number token after it. */
    private boolean continuesIdentifier(final String text, final String name, final int start) {
        final int end = start + name.length();
        return end < text.length() && this.isIdentifierPart(name.charAt(name.length() - 1))
                && this.isIdentifierPart(text.charAt(end));
    }

    /** Skips a whole string literal, unrestricted name, comment or identifier/number token, or a single other character. */
    private int nextTokenStart(final String text, final int index) {
        final int atomicTokenEnd = this.atomicTokenScannerHelper.atomicTokenEnd(text, index);
        if (atomicTokenEnd > index) {
            return atomicTokenEnd;
        }
        int next = index + 1;
        if (this.isIdentifierPart(text.charAt(index))) {
            while (next < text.length() && this.isIdentifierPart(text.charAt(next))) {
                next++;
            }
        }
        return next;
    }

    private boolean isIdentifierPart(final char character) {
        final boolean asciiLetterOrDigit = character < ASCII_LIMIT && Character.isLetterOrDigit(character);
        return asciiLetterOrDigit || character == '_';
    }

    /**
     * Returns the last segment of a qualified ({@code ::}) or feature-chain ({@code .}) name; separators inside a
     * quoted name belong to that name.
     */
    private String referenceLeaf(final String name) {
        final int namespaceSeparator = this.referenceNameSyntaxHelper.lastSeparatorOutsideQuotes(name,
                SysMLTokens.NAMESPACE_SEPARATOR);
        final int pathSeparator = this.referenceNameSyntaxHelper.lastSeparatorOutsideQuotes(name, SysMLTokens.PATH_SEPARATOR);
        int leafStart = 0;
        if (namespaceSeparator > pathSeparator) {
            leafStart = namespaceSeparator + SysMLTokens.NAMESPACE_SEPARATOR.length();
        } else if (pathSeparator >= 0) {
            leafStart = pathSeparator + SysMLTokens.PATH_SEPARATOR.length();
        }
        return name.substring(leafStart);
    }

    /** Text and UTF-16 ranges relative to the start of a buffered body. */
    private record Fragment(String text, List<ElementRange> elements, List<ReferenceRange> references) {
    }

    /** A fragment and its offset in the expanded text before appending it. */
    private record FragmentInsertion(Fragment fragment, int offset) {
    }

    /** Matched spelling and UTF-16 start offset; a negative start means no match. */
    private record ReferenceMatch(int startOffset, String matchedText) {
    }
}
