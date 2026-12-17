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
package org.eclipse.syson.sysml.linker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.StringJoiner;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.syson.sysml.parser.DanglingLink.Position;
import org.omg.sysml.lang.sysml.Element;
import org.omg.sysml.lang.sysml.Membership;

/**
 * A qualified name.
 *
 * @author <a href="mailto:yvan.lussaud@obeo.fr">Yvan Lussaud</a>
 */
public class QualifiedName {

    /**
     * The separator (::) constant.
     */
    public static final String SEPARATOR = "::";

    /**
     * The global ($) constant.
     */
    public static final String GLOBAL = "$";

    /**
     * The conjugated (~) constant.
     */
    public static final String CONJUGATED = "~";

    /**
     * Segments of the qualified name.
     */
    private final String[] segments;

    /**
     * Tells if the qualified name is conjugated (starts with <code>"~"</code>). If <code>true</code> the
     * <code>"~"</code> is not in the {@link #segments}.
     */
    private final boolean conjugated;

    /**
     * Tells if the qualified name is global (starts with <code>"$::"</code>). If <code>true</code> the
     * <code>"$::"</code> is not in the {@link #segments}.
     */
    private final boolean global;

    /**
     * The original source positions in occurrence order.
     */
    private final List<Position> sourcePositions;

    /**
     * Creates a qualified name with no source coordinates.
     *
     * @param qualifiedName
     *            the textual representation of the qualified name
     */
    public QualifiedName(String qualifiedName) {
        this(qualifiedName, -1, -1);
    }

    /**
     * Constructor.
     *
     * @param qualifiedName
     *            the {@link String} representation of the qualified name
     * @param originalStartLine
     *            the original start line
     * @param originalStartColumn
     *            the original start column in the line
     */
    public QualifiedName(String qualifiedName, int originalStartLine, int originalStartColumn) {
        this(qualifiedName, originalStartLine, originalStartColumn, -1, -1);
    }

    /**
     * Creates a qualified name with its original source range.
     *
     * @param qualifiedName
     *            the textual representation of the qualified name
     * @param originalStartLine
     *            the one-based start line, or -1 if unavailable
     * @param originalStartColumn
     *            the zero-based start column, or -1 if unavailable
     * @param originalEndLine
     *            the one-based exclusive end line, or -1 if unavailable
     * @param originalEndColumn
     *            the zero-based exclusive end column, or -1 if unavailable
     */
    public QualifiedName(String qualifiedName, int originalStartLine, int originalStartColumn, int originalEndLine, int originalEndColumn) {
        this(qualifiedName, new Position(originalStartLine, originalStartColumn, originalEndLine, originalEndColumn));
    }

    /**
     * Creates a qualified name for one parsed occurrence.
     *
     * @param qualifiedName
     *            the textual representation of the qualified name
     * @param position
     *            the source position of the occurrence
     */
    private QualifiedName(String qualifiedName, Position position) {
        this.sourcePositions = List.of(position);
        String[] tmpSegments = this.splitSegments(qualifiedName);

        if (tmpSegments[0].startsWith(CONJUGATED)) {
            this.conjugated = true;
            tmpSegments[0] = tmpSegments[0].substring(CONJUGATED.length());
        } else {
            this.conjugated = false;
        }

        if (GLOBAL.equals(tmpSegments[0])) {
            this.global = true;
            this.segments = Arrays.copyOfRange(tmpSegments, 1, tmpSegments.length);
        } else {
            this.global = false;
            this.segments = tmpSegments;
        }
        // un-escape each segment to match model names
        ParserUtils parserUtils = new ParserUtils();
        for (int i = 0; i < this.segments.length; i++) {
            if (this.segments[i].startsWith("'") && this.segments[i].endsWith("'")) {
                this.segments[i] = parserUtils.getStringValue(this.segments[i]);
            }
        }
    }

    /**
     * Creates the containment global qualified name used to identify a membership in diagnostics.
     *
     * @param membership
     *            the {@link Membership}
     */
    public QualifiedName(Membership membership) {
        List<String> nameSegments = new ArrayList<>();

        Membership currentMembership = membership;
        while (currentMembership != null) {
            if (currentMembership.getMemberName() != null) {
                nameSegments.add(currentMembership.getMemberName());
            } else if (currentMembership.getMemberShortName() != null) {
                nameSegments.add(currentMembership.getMemberShortName());
            } else {
                nameSegments.add("<" + currentMembership.getElementId() + ">");
            }

            if (currentMembership.eContainer() != null) {
                EObject grandParent = currentMembership.eContainer().eContainer();
                if (grandParent instanceof Membership grandParentMembership) {
                    currentMembership = grandParentMembership;
                } else {
                    currentMembership = null;
                }

            } else {
                currentMembership = null;
            }
        }
        Collections.reverse(nameSegments);

        this.segments = nameSegments.toArray(String[]::new);
        this.sourcePositions = List.of(new Position(-1, -1));
        this.conjugated = false;
        this.global = true;
    }

    /**
     * Constructor.
     *
     * @param segments
     *            the segments of the qualified name
     * @param sourcePositions
     *            the immutable list of source positions
     * @param conjugated
     *            tells if the qualified name is conjugated
     * @param global
     *            tells if the qualified name is global
     */
    private QualifiedName(String[] segments, List<Position> sourcePositions, boolean conjugated, boolean global) {
        this.segments = segments;
        this.sourcePositions = sourcePositions;
        this.conjugated = conjugated;
        this.global = global;
    }

    /**
     * Splits segments of the given qualified name preserving restricted names.
     *
     * @param qualifiedName
     *            the qualified name to split
     * @return the array of segments
     */
    private String[] splitSegments(String qualifiedName) {
        List<String> nameSegments = new ArrayList<>();
        int segmentStart = 0;
        int index = 0;
        boolean quoted = false;
        while (index < qualifiedName.length()) {
            char character = qualifiedName.charAt(index);
            if (quoted && character == '\\') {
                index += 2;
            } else if (!quoted && qualifiedName.startsWith(SEPARATOR, index)) {
                nameSegments.add(qualifiedName.substring(segmentStart, index));
                index += SEPARATOR.length();
                segmentStart = index;
            } else {
                if (character == '\'') {
                    quoted = !quoted;
                }
                index++;
            }
        }
        nameSegments.add(qualifiedName.substring(segmentStart));
        return nameSegments.toArray(String[]::new);
    }

    /**
     * Tells if the qualified name is conjugated (starts with <code>"~"</code>). If <code>true</code> the
     * <code>"~"</code> is not in the {@link #segments}.
     *
     * @return <code>true</code> if the qualified name is global (starts with <code>"$::"</code>), <code>false</code>
     *         otherwise
     */
    public boolean isConjugated() {
        return this.conjugated;
    }

    /**
     * Tells if the qualified name is global (starts with <code>"$::"</code>). If <code>true</code> the
     * <code>"$::"</code> is not in the {@link #segments}.
     *
     * @return <code>true</code> if the qualified name is global (starts with <code>"$::"</code>), <code>false</code>
     *         otherwise
     */
    public boolean isGlobal() {
        return this.global;
    }

    /**
     * Tells if this qualified name reference a local {@link Element}.
     *
     * @return <code>true</code> if this qualified name reference a local {@link Element}, <code>false</code> otherwise
     */
    public boolean isLocal() {
        return this.segments.length == 1;
    }

    /**
     * Tells if this qualified name is empty (has no segment).
     *
     * @return <code>true</code> if this qualified name is empty (has no segment), <code>false</code> otherwise
     */
    public boolean isEmpty() {
        return this.segments.length == 0;
    }

    /**
     * Gets the first segment of the qualified name.
     *
     * @return the first segment of the qualified name
     */
    public String getFirstSegment() {
        return this.segments[0];
    }

    /**
     * Gets the first segment as a local name using its already decoded value.
     *
     * @return the local qualified name for the first segment
     */
    public QualifiedName firstSegmentAsLocalName() {
        return new QualifiedName(new String[] { this.getFirstSegment() }, this.sourcePositions, false, false);
    }

    /**
     * Gets the last segment of the qualified name.
     *
     * @return the last segment of the qualified name
     */
    public String getLastSegment() {
        return this.segments[this.segments.length - 1];
    }

    /**
     * Gets the long notation.
     *
     * <ul>
     * <li>P -> P</li>
     * <li>~P -> P::~P</li>
     * <li>~N::P -> N::P::~P</li>
     * <li>~N::P::~P -> N::P</li>
     * <li>$::P -> $::P</li>
     * <li>~$::P -> $::P::~P</li>
     * <li>~$::N::P -> $::N::P::~P</li>
     * <li>~$::N::P::~P -> $::N::P</li>
     * </ul>
     *
     * @return the long notation
     */
    public QualifiedName getLongNotation() {
        QualifiedName res;

        if (this.isConjugated()) {
            String lastSegment = this.segments[this.segments.length - 1];
            if (lastSegment.startsWith(CONJUGATED)) {
                String[] tmpSegments = Arrays.copyOfRange(this.segments, 0, this.segments.length - 1);
                res = new QualifiedName(tmpSegments, this.sourcePositions, false, this.isGlobal());
            } else {
                String[] tmpSegments = Arrays.copyOfRange(this.segments, 0, this.segments.length + 1);
                tmpSegments[tmpSegments.length - 1] = CONJUGATED + tmpSegments[tmpSegments.length - 2];
                res = new QualifiedName(tmpSegments, this.sourcePositions, false, this.isGlobal());
            }
        } else {
            res = this;
        }

        return res;
    }

    /**
     * Gets the {@link QualifiedName} representing this {@link QualifiedName} without the first segment.
     *
     * @return the {@link QualifiedName} representing this {@link QualifiedName} without the first segment
     */
    public QualifiedName removeFirstSegment() {
        QualifiedName res;

        String[] localSegments;
        if (this.isConjugated()) {
            localSegments = this.getLongNotation().segments;
        } else {
            localSegments = this.segments;
        }
        String[] tmpSegments = Arrays.copyOfRange(localSegments, 1, localSegments.length);
        if (tmpSegments.length != 0) {
            res = new QualifiedName(tmpSegments, this.sourcePositions, false, false);
        } else {
            res = null;
        }

        return res;
    }

    @Override
    public int hashCode() {
        int hash = Arrays.hashCode(this.segments);
        hash = 31 * hash + Boolean.hashCode(this.global);
        return 31 * hash + Boolean.hashCode(this.conjugated);
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof QualifiedName other
                && this.global == other.global
                && this.conjugated == other.conjugated
                && Arrays.equals(this.segments, other.segments);
    }

    /**
     * Gets the start line of the first source occurrence.
     *
     * @return the original start line
     */
    public int getOriginalStartLine() {
        return this.sourcePositions.getFirst().line();
    }

    /**
     * Gets the start column of the first source occurrence.
     *
     * @return the original start column in the line
     */
    public int getOriginalStartColumn() {
        return this.sourcePositions.getFirst().charPositionInLine();
    }

    /**
     * Gets the exclusive end line of the first source occurrence.
     *
     * @return the one-based end line, or -1 if unavailable
     */
    public int getOriginalEndLine() {
        return this.sourcePositions.getFirst().endLine();
    }

    /**
     * Gets the exclusive end column of the first source occurrence.
     *
     * @return the zero-based end column, or -1 if unavailable
     */
    public int getOriginalEndColumn() {
        return this.sourcePositions.getFirst().endCharPositionInLine();
    }

    /**
     * Gets the original range of every occurrence represented by this name.
     *
     * @return the immutable list of source positions in occurrence order
     */
    public List<Position> getSourcePositions() {
        return this.sourcePositions;
    }

    /**
     * Copies the name with the source positions of its occurrences.
     *
     * @param positions
     *            the nonempty list of source positions
     * @return the same name with the given positions
     */
    QualifiedName withSourcePositions(List<Position> positions) {
        return new QualifiedName(this.segments, List.copyOf(positions), this.conjugated, this.global);
    }

    @Override
    public String toString() {
        StringJoiner res;

        if (this.isConjugated()) {
            res = new StringJoiner(SEPARATOR, CONJUGATED, "");
        } else {
            res = new StringJoiner(SEPARATOR);
        }

        if (this.isGlobal()) {
            res.add(GLOBAL);
        }
        for (String name : this.segments) {
            if (name.indexOf(':') >= 0) {
                res.add("'" + name.replace("\\", "\\\\").replace("'", "\\'") + "'");
            } else {
                res.add(name);
            }
        }

        return res.toString();
    }

}
