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
import org.eclipse.emf.compare.match.DefaultEqualityHelperFactory;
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

    private final WeightProvider.Descriptor.Registry weights = SysMLWeightProvider.registry();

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
        final ResourceSetImpl leftScope = view(left);
        final ResourceSetImpl rightScope = view(right);
        try {
            return this.engine().compare(new DefaultComparisonScope(leftScope, rightScope, null));
        } finally {
            detachChangeTrackers(List.of(leftScope, rightScope));
        }
    }

    /**
     * Builds an EMF Compare engine that ignores identifiers, weights SysML features and leaves computed features out
     * of the differences.
     */
    private EMFCompare engine() {
        final var matchEngines = new MatchEngineFactoryRegistryImpl();
        matchEngines.add(new MatchEngineFactoryImpl(UseIdentifiers.NEVER, this.weights) {
            @Override
            public IMatchEngine getMatchEngine() {
                return SysMLModelComparator.this.documentMatchEngine();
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
    private IMatchEngine documentMatchEngine() {
        final IEObjectMatcher perDocument = (comparison, left, right, origin, monitor) -> {
            final Map<URI, List<EObject>> leftDocuments = groupByDocument(left);
            final Map<URI, List<EObject>> rightDocuments = groupByDocument(right);
            final Map<URI, List<EObject>> originDocuments = groupByDocument(origin);
            final Set<URI> documents = new LinkedHashSet<>(leftDocuments.keySet());
            documents.addAll(rightDocuments.keySet());
            documents.addAll(originDocuments.keySet());
            for (final URI document : documents) {
                this.createMatches(comparison, leftDocuments.getOrDefault(document, List.of()), rightDocuments.getOrDefault(document, List.of()),
                        originDocuments.getOrDefault(document, List.of()), monitor);
            }
        };
        return new DefaultMatchEngine(perDocument, new DefaultComparisonFactory(new DefaultEqualityHelperFactory()));
    }

    /**
     * Matches the elements of the versions of a single document using their content fingerprints.
     */
    private void createMatches(final Comparison comparison, final List<EObject> left, final List<EObject> right, final List<EObject> origin,
            final Monitor monitor) {
        final IEObjectMatcher matcher = new ContentHashEObjectMatcher(this.weights, new SysMLContentHasher(this.weights));
        matcher.createMatches(comparison, left.iterator(), right.iterator(), origin.iterator(), monitor);
    }

    private static Map<URI, List<EObject>> groupByDocument(final Iterator<? extends EObject> objects) {
        final Map<URI, List<EObject>> documents = new LinkedHashMap<>();
        objects.forEachRemaining(object -> documents.computeIfAbsent(object.eResource().getURI(), uri -> new ArrayList<>()).add(object));
        return documents;
    }

    /**
     * Wraps documents in a resource set that lists them without becoming their owner, so they stay in their original
     * resource set and keep resolving their references there.
     */
    private static ResourceSetImpl view(final List<? extends Resource> documents) {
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
    private static void detachChangeTrackers(final List<ResourceSetImpl> scopes) {
        final Set<Adapter> trackers = new HashSet<>();
        scopes.forEach(scope -> scope.eAdapters().stream().filter(ResourceChangeAdapter.class::isInstance).forEach(trackers::add));
        scopes.forEach(scope -> {
            scope.getResources().forEach(resource -> resource.eAdapters().removeAll(trackers));
            scope.eAdapters().removeAll(trackers);
        });
    }
}
