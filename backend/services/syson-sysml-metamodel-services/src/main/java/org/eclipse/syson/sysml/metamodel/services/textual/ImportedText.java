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
package org.eclipse.syson.sysml.metamodel.services.textual;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.syson.sysml.parser.adapter.ITextAdapter;
import org.eclipse.syson.sysml.parser.adapter.KeywordAdapter;

/**
 * Carries the way a user wrote an imported element over to another element of the same type.
 * <p>
 * The import of a textual document records on the SysON elements it creates which of the equivalent keywords were
 * written, such as {@code specializes} or {@code :>} ({@link KeywordAdapter}), and how references were spelled, such as
 * {@code kitchen::oven} ({@link ImportedReferenceText}). {@link SysONTextSerializer} uses these records to give the
 * user's text back. They are adapters, not model content: an element copied from an imported one, for instance when a
 * textual draft is merged into a model, is otherwise exported in SysON's own wording.
 * </p>
 * <p>
 * A spelling can be carried into another model: the serializer only writes a spelling that still designates the
 * reference target from the place of the reference, and computes a name otherwise.
 * </p>
 * <p>
 * Nothing is carried between elements of different types, whose records would not apply.
 * </p>
 *
 * @author cbrun
 */
public final class ImportedText {

    /**
     * Gives an element the keywords recorded by the import of another one, in place of its own.
     *
     * @param source
     *            the imported element.
     * @param target
     *            an element of the same type, holding the same content.
     * @return {@code true} if the keywords were carried, {@code false} if the elements have different types.
     */
    public boolean copyKeywords(EObject source, EObject target) {
        boolean sameType = this.haveSameType(source, target);
        if (sameType) {
            target.eAdapters().removeIf(KeywordAdapter.class::isInstance);
            List<KeywordAdapter> keywords = source.eAdapters().stream().filter(KeywordAdapter.class::isInstance).map(KeywordAdapter.class::cast).toList();
            target.eAdapters().addAll(keywords);
        }
        return sameType;
    }

    /**
     * Gives an element the spelling recorded by the import of another one for a reference, in place of its own.
     * <p>
     * The target element is left without spelling for that reference when the imported element has none.
     * </p>
     *
     * @param source
     *            the imported element.
     * @param target
     *            an element of the same type, whose reference has the same targets as in the imported element.
     * @param reference
     *            the reference whose spelling is carried over.
     * @return {@code true} if the spelling was carried, {@code false} if the elements have different types.
     */
    public boolean copyReferenceSpelling(EObject source, EObject target, EReference reference) {
        boolean sameType = this.haveSameType(source, target);
        if (sameType) {
            target.eAdapters().removeIf(adapter -> adapter instanceof ImportedReferenceText text && text.spells(reference));
            List<ImportedReferenceText> spellings = source.eAdapters().stream()
                    .filter(adapter -> adapter instanceof ImportedReferenceText text && text.spells(reference))
                    .map(adapter -> ((ImportedReferenceText) adapter).copy())
                    .toList();
            target.eAdapters().addAll(spellings);
        }
        return sameType;
    }

    /** Carries all reference spellings to a newly copied element of the same type. */
    public void copyReferenceSpellings(EObject source, EObject copy) {
        source.eAdapters().stream().filter(ImportedReferenceText.class::isInstance)
                .map(ImportedReferenceText.class::cast).map(ImportedReferenceText::copy)
                .forEach(copy.eAdapters()::add);
    }

    /**
     * Tells whether the import recorded that an element was written with an explicit {@code ref}.
     *
     * @param element
     *            an element.
     * @return {@code true} if the element is exported with the {@code ref} it was written with.
     */
    public boolean hasExplicitRef(EObject element) {
        return element.eAdapters().contains(ITextAdapter.EXPLICIT_REF_PREFIX);
    }

    /**
     * Records whether an element is written with an explicit {@code ref}, which the serializer keeps even where it
     * changes nothing on import.
     *
     * @param element
     *            an element.
     * @param explicitRef
     *            whether the element is written with {@code ref}.
     */
    public void setExplicitRef(EObject element, boolean explicitRef) {
        if (!explicitRef) {
            element.eAdapters().remove(ITextAdapter.EXPLICIT_REF_PREFIX);
        } else if (!this.hasExplicitRef(element)) {
            element.eAdapters().add(ITextAdapter.EXPLICIT_REF_PREFIX);
        }
    }

    /**
     * Gives copied elements the keywords recorded on their originals, which copying leaves out, so that a change of
     * keywords can be told from the copies.
     *
     * @param copies
     *            the copies, by original, such as an {@link org.eclipse.emf.ecore.util.EcoreUtil.Copier} after it copied
     *            the references.
     */
    public void copyKeywords(Map<EObject, EObject> copies) {
        copies.forEach(this::copyKeywords);
    }

    private boolean haveSameType(EObject source, EObject target) {
        return Objects.requireNonNull(source).eClass() == Objects.requireNonNull(target).eClass();
    }
}
