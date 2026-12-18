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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.antlr.v4.runtime.CharStreams;
import org.eclipse.emf.common.notify.Notification;
import org.eclipse.emf.common.notify.Notifier;
import org.eclipse.syson.sysml.parser.internal.SysMLLexer;
import org.omg.sysml.lang.sysml.SysMLPackage;

/**
 * Immutable implementation of {@link INumericLiteralFormatAdapter}.
 *
 * @author ylussaud
 */
public class NumericLiteralFormatAdapter extends AbstractTextAdapter implements INumericLiteralFormatAdapter {

    private static final Pattern NUMERIC_LITERAL = Pattern.compile(
            "(?:(?<integer>[0-9]+)(?<decimal>\\.(?<fraction>[0-9]*))?|(?<decimalOnly>\\.(?<fractionOnly>[0-9]+)))"
                    + "(?:(?<marker>[eE])(?<sign>[+-]?)(?<exponent>[0-9]+))?");

    private final String integerDigits;

    private final boolean decimalPoint;

    private final String fractionalDigits;

    private final String exponentMarker;

    private final String exponentSign;

    private final String exponentDigits;

    private final String sourceLiteral;

    private Notifier target;

    /**
     * Creates the adapter.
     *
     * @param integerDigits
     *            the digits before the decimal point or exponent marker
     * @param decimalPoint
     *            whether the source literal contained a decimal point
     * @param fractionalDigits
     *            the digits after the decimal point
     * @param exponentMarker
     *            the exponent marker
     * @param exponentSign
     *            the exponent sign
     * @param exponentDigits
     *            the exponent digits
     */
    public NumericLiteralFormatAdapter(String integerDigits, boolean decimalPoint, String fractionalDigits,
            String exponentMarker, String exponentSign, String exponentDigits) {
        this.integerDigits = integerDigits;
        this.decimalPoint = decimalPoint;
        this.fractionalDigits = fractionalDigits;
        this.exponentMarker = exponentMarker;
        this.exponentSign = exponentSign;
        this.exponentDigits = exponentDigits;
        this.sourceLiteral = null;
    }

    /**
     * Creates an adapter by parsing a numeric literal token into structured formatting parts.
     *
     * @param literalText
     *            the numeric literal token text
     */
    public NumericLiteralFormatAdapter(String literalText) {
        this(literalText, null);
    }

    /**
     * Creates an adapter by parsing numeric text and recording its source spelling when it contains notes.
     *
     * @param literalText
     *            the numeric text
     * @param sourceLiteral
     *            the source spelling with notes, or {@code null} if there are none
     */
    public NumericLiteralFormatAdapter(String literalText, String sourceLiteral) {
        Matcher matcher = NUMERIC_LITERAL.matcher(literalText);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Unsupported numeric literal format: " + literalText);
        }
        this.integerDigits = this.nullToEmpty(matcher.group("integer"));
        this.decimalPoint = matcher.group("decimal") != null || matcher.group("decimalOnly") != null;
        this.fractionalDigits = this.firstNonNull(matcher.group("fraction"), matcher.group("fractionOnly"));
        this.exponentMarker = this.nullToEmpty(matcher.group("marker"));
        this.exponentSign = this.nullToEmpty(matcher.group("sign"));
        this.exponentDigits = this.nullToEmpty(matcher.group("exponent"));
        this.sourceLiteral = sourceLiteral;
    }

    /**
     * Returns an empty string when the supplied formatting part is absent.
     *
     * @param value the optional formatting part
     * @return the formatting part or an empty string
     */
    private String nullToEmpty(String value) {
        String result = value;
        if (result == null) {
            result = "";
        }
        return result;
    }

    /**
     * Returns the first available fractional part.
     *
     * @param first the fraction following integer digits
     * @param second the fraction without integer digits
     * @return the first available fraction or an empty string
     */
    private String firstNonNull(String first, String second) {
        String result = first;
        if (result == null) {
            result = this.nullToEmpty(second);
        }
        return result;
    }

    @Override
    public String getIntegerDigits() {
        return this.integerDigits;
    }

    @Override
    public boolean hasDecimalPoint() {
        return this.decimalPoint;
    }

    @Override
    public String getFractionalDigits() {
        return this.fractionalDigits;
    }

    @Override
    public String getExponentMarker() {
        return this.exponentMarker;
    }

    @Override
    public String getExponentSign() {
        return this.exponentSign;
    }

    @Override
    public String getExponentDigits() {
        return this.exponentDigits;
    }

    @Override
    public String sourceLiteral() {
        if (this.sourceLiteral == null) {
            return this.formattedLiteral();
        }
        return this.sourceLiteral;
    }

    @Override
    public void notifyChanged(Notification notification) {
        if (notification.getNotifier() == this.target && this.isNumericValueFeature(notification.getFeature())
                && this.target != null
                && !Objects.equals(notification.getOldValue(),
                        notification.getNewValue())) {
            this.preserveNotes();
            this.target.eAdapters().remove(this);
        }
    }

    /**
     * Preserves any notes from {@link #sourceLiteral} to attach them as trailing comments.
     */
    private void preserveNotes() {
        List<ParsedComment> notes = this.embeddedNotes();
        if (!notes.isEmpty()) {
            CommentAdapter comments = new CommentAdapter();
            notes.forEach(comments::addTrailingComment);
            this.target.eAdapters().add(comments);
        }
    }

    @Override
    public List<ParsedComment> embeddedNotes() {
        if (this.sourceLiteral == null) {
            return List.of();
        }
        SysMLLexer lexer = new SysMLLexer(CharStreams.fromString(this.sourceLiteral));
        lexer.removeErrorListeners();
        List<ParsedComment> notes = new ArrayList<>();
        for (var token : lexer.getAllTokens()) {
            ParsedComment comment = ParsedComment.fromNoteToken(token);
            if (comment != null) {
                notes.add(comment);
            }
        }
        return List.copyOf(notes);
    }

    private boolean isNumericValueFeature(Object feature) {
        return feature == SysMLPackage.eINSTANCE.getLiteralInteger_Value()
                || feature == SysMLPackage.eINSTANCE.getLiteralRational_Value();
    }

    @Override
    public Notifier getTarget() {
        return this.target;
    }

    @Override
    public void setTarget(Notifier newTarget) {
        this.target = newTarget;
    }

    @Override
    public boolean isAdapterForType(Object type) {
        return type == INumericLiteralFormatAdapter.class || super.isAdapterForType(type);
    }

}
