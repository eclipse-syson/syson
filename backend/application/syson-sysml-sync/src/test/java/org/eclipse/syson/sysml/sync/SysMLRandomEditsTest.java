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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.syson.sysml.Definition;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.Usage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Merges random concurrent edits made on separate parts of a realistic model.
 * <p>
 * For each seed, Alice and Bob each make a few random edits (renames, deletions, additions, documentation) to
 * elements that are neither the same nor nested in one another. Alice's edited model is exported and imported again,
 * as a draft written as text; Bob's edits stay in the live model. Such edits never conflict: merging the draft must
 * need no decision and give the model obtained by making both sets of edits one after the other, while every element
 * kept by Bob retains its identity.
 * </p>
 *
 * @author cbrun
 */
public class SysMLRandomEditsTest {

    private static final String DOCUMENT = "Model.sysml";

    private static final String ORIGIN = SysMLTextualDocuments.read("threeway/scenarios/vehicle-model/origin.sysml");

    private static final int EDITS_PER_USER = 4;

    private static final int MAX_ATTEMPTS = 1000;

    private static final int ATTEMPTS_PER_DRAW = 100;

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    static Stream<Long> seeds() {
        return IntStream.rangeClosed(1, 25).mapToObj(Long::valueOf);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    public void mergesSeparateRandomEdits(long seed) {
        Resource origin = this.documents.load(DOCUMENT, ORIGIN);
        List<Edit> edits = new EditGenerator(origin, new Random(seed)).generate();
        List<Edit> alice = edits.subList(0, EDITS_PER_USER);
        List<Edit> bob = edits.subList(EDITS_PER_USER, edits.size());

        Resource draftModel = this.documents.load(DOCUMENT, ORIGIN);
        this.apply(draftModel, alice);
        Resource draft = this.documents.load(DOCUMENT, this.documents.serialize(draftModel));
        Resource current = this.documents.load(DOCUMENT, ORIGIN);
        this.apply(current, bob);
        Resource expected = this.documents.load(DOCUMENT, ORIGIN);
        this.apply(expected, edits);
        Map<String, Element> kept = SysMLTextualDocuments.namedElements(List.of(current));
        kept.keySet().retainAll(SysMLTextualDocuments.namedElements(List.of(expected)).keySet());

        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(origin), List.of(current), List.of(draft)).session().orElseThrow();

        assertThat(session.pendingConflicts()).as("conflicts for " + edits).isEmpty();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(this.documents.serializeModelOnly(current)).as("merge of " + edits).isEqualTo(this.documents.serializeModelOnly(expected));
        assertThat(SysMLTextualDocuments.foreignReferences(current)).isEmpty();
        Map<String, Element> afterMerge = SysMLTextualDocuments.namedElements(List.of(current));
        assertThat(kept).allSatisfy((qualifiedName, element) -> assertThat(afterMerge.get(qualifiedName)).as(qualifiedName).isSameAs(element));
        this.documents.reimport(current);
    }

    /**
     * Makes edits on a version, resolving all their elements first so that an edit can refer to an element another
     * edit renames.
     */
    private void apply(Resource version, List<Edit> edits) {
        SysMLModelEdits model = new SysMLModelEdits(version);
        List<Element[]> resolved = edits.stream().map(edit -> new Element[] { model.element(edit.target()), this.typeOf(model, edit) }).toList();
        for (int index = 0; index < edits.size(); index++) {
            Edit edit = edits.get(index);
            Element target = resolved.get(index)[0];
            switch (edit.kind()) {
                case RENAME -> model.rename(target, edit.name());
                case DELETE -> model.delete(target);
                case ADD_DEFINITION -> model.addPartDefinition(target, edit.name());
                case ADD_PART -> model.addPart(target, edit.name(), (Type) resolved.get(index)[1]);
                case DOCUMENT -> model.document(target, edit.name());
                default -> fail("Unknown edit: " + edit.kind());
            }
        }
    }

    private Element typeOf(SysMLModelEdits model, Edit edit) {
        Element type = null;
        if (edit.type() != null) {
            type = model.element(edit.type());
        }
        return type;
    }

    /**
     * The kinds of random edits.
     */
    private enum Kind {
        RENAME, DELETE, ADD_DEFINITION, ADD_PART, DOCUMENT
    }

    /**
     * A random edit on the element of a given qualified name in the origin.
     *
     * @param kind
     *            what the edit does.
     * @param target
     *            the edited element, or the owner of the added one.
     * @param type
     *            the type of an added part, if any.
     * @param name
     *            the new name, the name of the added element or the documentation text.
     */
    private record Edit(Kind kind, String target, String type, String name) {
    }

    /**
     * Draws edits on separate elements: no edited element is, contains or is contained by another edited one.
     */
    private static final class EditGenerator {

        private final Random random;

        private final Map<String, Element> elements;

        private final Set<String> touched = new java.util.HashSet<>();

        private final Set<EObject> referenced = Collections.newSetFromMap(new IdentityHashMap<>());

        EditGenerator(Resource origin, Random random) {
            this.random = random;
            // Named elements are keyed by their metaclass and qualified name.
            this.elements = new java.util.TreeMap<>();
            SysMLTextualDocuments.namedElements(List.of(origin)).forEach((key, element) -> this.elements.put(key.substring(key.indexOf(' ') + 1), element));
            // Editing the root package would leave no other element to edit separately.
            this.elements.keySet().removeIf(qualifiedName -> !qualifiedName.contains("::"));
            origin.getAllContents().forEachRemaining(object -> {
                for (EReference reference : object.eClass().getEAllReferences()) {
                    if (!reference.isContainment() && !reference.isContainer() && !reference.isDerived() && object.eIsSet(reference)) {
                        Object value = object.eGet(reference, false);
                        if (value instanceof List<?> list) {
                            list.forEach(target -> this.referenced.add((EObject) target));
                        } else {
                            this.referenced.add((EObject) value);
                        }
                    }
                }
            });
        }

        /**
         * Draws the edits of both users, starting over when the edits drawn so far leave too few separate elements.
         */
        List<Edit> generate() {
            List<Edit> edits = new ArrayList<>();
            for (int attempt = 0; attempt < MAX_ATTEMPTS && edits.size() < 2 * EDITS_PER_USER; attempt++) {
                if (attempt % ATTEMPTS_PER_DRAW == 0) {
                    edits.clear();
                    this.touched.clear();
                }
                Edit edit = this.draw(edits.size());
                if (edit != null) {
                    edits.add(edit);
                }
            }
            assertThat(edits).as("random edits").hasSize(2 * EDITS_PER_USER);
            return edits;
        }

        private Edit draw(int index) {
            String user = "Bob";
            if (index < EDITS_PER_USER) {
                user = "Alice";
            }
            String suffix = user + index;
            Kind kind = Kind.values()[this.random.nextInt(Kind.values().length)];
            Edit edit = null;
            switch (kind) {
                case RENAME -> edit = this.pick(element -> element instanceof Definition || element instanceof Usage)
                        .map(target -> new Edit(kind, target, null, "renamed" + suffix)).orElse(null);
                case DELETE -> edit = this.pick(element -> (element instanceof PartUsage || element instanceof PartDefinition) && this.isUnreferenced(element))
                        .map(target -> new Edit(kind, target, null, null)).orElse(null);
                case ADD_DEFINITION -> edit = this.pick(Package.class::isInstance).map(target -> new Edit(kind, target, null, "Added" + suffix)).orElse(null);
                case ADD_PART -> {
                    String owner = this.pick(PartDefinition.class::isInstance).orElse(null);
                    String type = this.pick(PartDefinition.class::isInstance).orElse(null);
                    if (owner != null && type != null && !owner.equals(type)) {
                        edit = new Edit(kind, owner, type, "added" + suffix);
                    }
                }
                case DOCUMENT -> edit = this.pick(Definition.class::isInstance).map(target -> new Edit(kind, target, null, "Written by " + suffix + ".")).orElse(null);
                default -> fail("Unknown edit: " + kind);
            }
            if (edit != null && this.isFree(edit.target()) && (edit.type() == null || this.isFree(edit.type()))) {
                this.touched.add(edit.target());
                if (edit.type() != null) {
                    this.touched.add(edit.type());
                }
            } else {
                edit = null;
            }
            return edit;
        }

        private java.util.Optional<String> pick(java.util.function.Predicate<Element> filter) {
            List<String> candidates = this.elements.entrySet().stream().filter(entry -> filter.test(entry.getValue())).map(Map.Entry::getKey).sorted().toList();
            java.util.Optional<String> picked = java.util.Optional.empty();
            if (!candidates.isEmpty()) {
                picked = java.util.Optional.of(candidates.get(this.random.nextInt(candidates.size())));
            }
            return picked;
        }

        /**
         * Tells whether an element is neither edited nor nested in or around an edited element.
         */
        private boolean isFree(String qualifiedName) {
            return this.touched.stream().noneMatch(other -> other.equals(qualifiedName) || other.startsWith(qualifiedName + "::") || qualifiedName.startsWith(other + "::"));
        }

        private boolean isUnreferenced(Element element) {
            Set<EObject> subtree = Collections.newSetFromMap(new IdentityHashMap<>());
            subtree.add(element);
            element.eAllContents().forEachRemaining(subtree::add);
            return subtree.stream().noneMatch(this.referenced::contains);
        }
    }
}
