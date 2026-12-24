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
package org.eclipse.syson.sysml.sync.compare;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import org.eclipse.emf.common.notify.Adapter;
import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.Monitor;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.EMFCompare;
import org.eclipse.emf.compare.diff.DefaultDiffEngine;
import org.eclipse.emf.compare.diff.FeatureFilter;
import org.eclipse.emf.compare.match.DefaultComparisonFactory;
import org.eclipse.emf.compare.match.DefaultMatchEngine;
import org.eclipse.emf.compare.match.IMatchEngine;
import org.eclipse.emf.compare.match.eobject.IEObjectMatcher;
import org.eclipse.emf.compare.match.eobject.WeightProvider;
import org.eclipse.emf.compare.match.hash.ContentHashEObjectMatcher;
import org.eclipse.emf.compare.match.impl.MatchEngineFactoryImpl;
import org.eclipse.emf.compare.match.impl.MatchEngineFactoryRegistryImpl;
import org.eclipse.emf.compare.merge.ResourceChangeAdapter;
import org.eclipse.emf.compare.scope.DefaultComparisonScope;
import org.eclipse.emf.compare.utils.UseIdentifiers;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;

/**
 * Compares versions of SysML documents expressed in the SysON runtime metamodel.
 * <p>
 * The versions are typically obtained by importing textual SysML files: every import creates new elements with new
 * identifiers, so this comparator never relies on identifiers and matches elements by content. Each version is a list
 * of document resources; resources with the same URI in two versions are versions of the same document, and elements
 * are only matched within a document so that look-alike anonymous elements of unrelated files cannot be confused.
 * </p>
 * <p>
 * The compared resources are neither moved nor modified: they stay in their own resource sets, which may also hold the
 * libraries their references point to.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLModelComparator {

    private final WeightProvider.Descriptor.Registry weights = new SysMLWeightProvider().registry();

    /**
     * Compares two versions of a set of documents.
     * <p>
     * The differences of the result describe how to turn {@code left} into {@code right}; merging them from right to
     * left synchronizes the left documents with the right ones.
     * </p>
     *
     * @param left
     *            the documents of the first version.
     * @param right
     *            the documents of the second version.
     * @return the EMF Compare comparison of both versions, whose diagnostic reports the errors met while comparing, if
     *         any.
     */
    public Comparison compare(final List<? extends Resource> left, final List<? extends Resource> right) {
        return this.run(left, right, null, null);
    }

    /**
     * Compares two versions of a set of documents that both derive from a common origin.
     * <p>
     * Each difference of the result is either a change made on the left side or a change made on the right side since
     * the origin, and EMF Compare reports the changes of both sides that overlap as conflicts. Merging a right change
     * from right to left applies it to the left documents.
     * </p>
     *
     * @param left
     *            the documents of the first version.
     * @param right
     *            the documents of the second version.
     * @param origin
     *            the documents of the version both sides derive from.
     * @return the EMF Compare comparison of the three versions, whose diagnostic reports the errors met while
     *         comparing, if any.
     */
    public Comparison compare(final List<? extends Resource> left, final List<? extends Resource> right, final List<? extends Resource> origin) {
        return this.run(left, right, Objects.requireNonNull(origin), null);
    }

    /** Compares a textual draft and reports rename candidates whose identity could not be established. */
    public Comparison compareTextualDraft(List<? extends Resource> left, List<? extends Resource> draft, List<? extends Resource> origin,
            Consumer<String> reportAmbiguity) {
        return this.run(left, draft, Objects.requireNonNull(origin), Objects.requireNonNull(reportAmbiguity));
    }

    /**
     * Runs a two-way comparison when {@code origin} is {@code null}, a three-way comparison otherwise.
     */
    private Comparison run(final List<? extends Resource> left, final List<? extends Resource> right, final List<? extends Resource> origin,
            Consumer<String> reportAmbiguity) {
        final List<ResourceSetImpl> scopes = new ArrayList<>(List.of(this.view(left), this.view(right)));
        ResourceSetImpl originScope = null;
        if (origin != null) {
            originScope = this.view(origin);
            scopes.add(originScope);
        }
        try {
            return this.engine(reportAmbiguity).compare(new DefaultComparisonScope(scopes.get(0), scopes.get(1), originScope));
        } finally {
            this.detachChangeTrackers(scopes);
        }
    }

    /**
     * Builds an EMF Compare engine that ignores identifiers, weights SysML features and leaves computed features out
     * of the differences.
     */
    private EMFCompare engine(Consumer<String> reportAmbiguity) {
        final var matchEngines = new MatchEngineFactoryRegistryImpl();
        matchEngines.add(new MatchEngineFactoryImpl(UseIdentifiers.NEVER, this.weights) {
            @Override
            public IMatchEngine getMatchEngine() {
                return SysMLModelComparator.this.documentMatchEngine(reportAmbiguity);
            }
        });
        final var diffEngine = new DefaultDiffEngine() {
            @Override
            protected FeatureFilter createFeatureFilter() {
                return new SysMLFeatureFilter();
            }
        };
        return EMFCompare.builder().setMatchEngineFactoryRegistry(matchEngines).setDiffEngine(diffEngine).build();
    }

    /**
     * Creates a match engine that matches elements document by document, so that candidates are only searched among
     * the versions of the same file.
     */
    private IMatchEngine documentMatchEngine(Consumer<String> reportAmbiguity) {
        final IEObjectMatcher perDocument = (comparison, left, right, origin, monitor) -> {
            final Map<URI, List<EObject>> leftDocuments = this.groupByDocument(left);
            final Map<URI, List<EObject>> rightDocuments = this.groupByDocument(right);
            final Map<URI, List<EObject>> originDocuments = this.groupByDocument(origin);
            final Set<URI> documents = new LinkedHashSet<>(leftDocuments.keySet());
            documents.addAll(rightDocuments.keySet());
            documents.addAll(originDocuments.keySet());
            for (final URI document : documents) {
                this.createMatches(comparison, leftDocuments.getOrDefault(document, List.of()), rightDocuments.getOrDefault(document, List.of()),
                        originDocuments.getOrDefault(document, List.of()), monitor, reportAmbiguity);
            }
        };
        return new DefaultMatchEngine(perDocument, new DefaultComparisonFactory(new SysMLEqualityHelperFactory()));
    }

    /**
     * Matches the elements of the versions of a single document.
     * <p>
     * Two-way comparisons use content fingerprints, which match large documents quickly and tell apart anonymous
     * siblings such as identical comments. Three-way comparisons relate the versions through the SysML structure, so
     * that changes made on both sides at the same place are reported as conflicts rather than lost.
     * </p>
     */
    private void createMatches(final Comparison comparison, final List<EObject> left, final List<EObject> right, final List<EObject> origin,
            final Monitor monitor, Consumer<String> reportAmbiguity) {
        final IEObjectMatcher matcher;
        if (origin.isEmpty()) {
            matcher = new ContentHashEObjectMatcher(this.weights, new SysMLContentHasher(this.weights));
        } else {
            matcher = new SysMLStructuralMatcher(reportAmbiguity);
        }
        matcher.createMatches(comparison, left.iterator(), right.iterator(), origin.iterator(), monitor);
    }

    /**
     * Groups comparison candidates by their document URI.
     *
     * @param objects
     *            the candidates to collect
     * @return the candidates in each document, preserving encounter order
     */
    private Map<URI, List<EObject>> groupByDocument(final Iterator<? extends EObject> objects) {
        final Map<URI, List<EObject>> documents = new LinkedHashMap<>();
        objects.forEachRemaining(object -> documents.computeIfAbsent(object.eResource().getURI(), uri -> new ArrayList<>()).add(object));
        return documents;
    }

    /**
     * Wraps documents in a resource set that lists them without becoming their owner, so they stay in their original
     * resource set and keep resolving their references there.
     */
    private ResourceSetImpl view(final List<? extends Resource> documents) {
        Objects.requireNonNull(documents);
        return new ResourceSetImpl() {
            @Override
            public EList<Resource> getResources() {
                return new BasicEList<>(documents);
            }
        };
    }

    /**
     * Removes the resource change trackers EMF Compare installs on the compared resources.
     * <p>
     * They are meant for editors that keep a comparison up to date; here they would keep every comparison alive as
     * long as the documents live.
     * </p>
     */
    private void detachChangeTrackers(final List<ResourceSetImpl> scopes) {
        final Set<Adapter> trackers = new HashSet<>();
        scopes.forEach(scope -> scope.eAdapters().stream().filter(ResourceChangeAdapter.class::isInstance).forEach(trackers::add));
        scopes.forEach(scope -> {
            scope.getResources().forEach(resource -> resource.eAdapters().removeAll(trackers));
            scope.eAdapters().removeAll(trackers);
        });
    }
}
