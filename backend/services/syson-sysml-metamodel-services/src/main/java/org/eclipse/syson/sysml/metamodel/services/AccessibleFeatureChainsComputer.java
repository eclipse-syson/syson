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
package org.eclipse.syson.sysml.metamodel.services;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators.AbstractSpliterator;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.Type;

/**
 * Computes accessible feature chains from a given context {@link Type}.
 *
 * @author Arthur Daussy
 */
public class AccessibleFeatureChainsComputer {

    /**
     * Identifies the default order so traversal can retain an iterator without materializing memberships.
     */
    private static final BiFunction<Type, List<FeatureMembership>, List<FeatureMembership>> DEFAULT_MEMBERSHIP_ORDER = (type, memberships) -> memberships;

    private final Type context;

    private final BiPredicate<Type, Feature> shouldTraverseFeature;

    private final BiPredicate<Type, List<Feature>> shouldIncludeFeatureChain;
    private final BiFunction<Type, List<FeatureMembership>, List<FeatureMembership>> membershipOrder;

    /**
     * Creates a feature-chain computation preserving the effective membership order of each visited context.
     *
     * @param context
     *            the non-null root accessing context from which feature chains are discovered
     * @param shouldTraverseFeature
     *            a predicate receiving the current accessing context and a candidate feature; returning {@code false}
     *            skips the feature and its descendants; {@code null} accepts every candidate
     * @param shouldIncludeFeatureChain
     *            a predicate receiving the root context and an immutable candidate chain; returning {@code false}
     *            omits the chain from the results but still allows traversal of its descendants; {@code null} includes
     *            every chain
     */
    public AccessibleFeatureChainsComputer(Type context, BiPredicate<Type, Feature> shouldTraverseFeature, BiPredicate<Type, List<Feature>> shouldIncludeFeatureChain) {
        this(context, shouldTraverseFeature, shouldIncludeFeatureChain, DEFAULT_MEMBERSHIP_ORDER);
    }

    /**
     * Creates a feature-chain computation with a custom order for the effective memberships of each visited context.
     *
     * @param context
     *            the non-null root accessing context from which feature chains are discovered
     * @param shouldTraverseFeature
     *            a predicate receiving the current accessing context and a candidate feature; returning {@code false}
     *            skips the feature and its descendants; {@code null} accepts every candidate
     * @param shouldIncludeFeatureChain
     *            a predicate receiving the root context and an immutable candidate chain; returning {@code false}
     *            omits the chain from the results but still allows traversal of its descendants; {@code null} includes
     *            every chain
     * @param membershipOrder
     *            a non-null function receiving each current accessing context and its effective memberships as traversal
     *            reaches it, after excluding inherited memberships when inherited expansion is blocked; it must return
     *            a non-null list containing the same memberships in the desired traversal order
     */
    public AccessibleFeatureChainsComputer(Type context, BiPredicate<Type, Feature> shouldTraverseFeature, BiPredicate<Type, List<Feature>> shouldIncludeFeatureChain,
            BiFunction<Type, List<FeatureMembership>, List<FeatureMembership>> membershipOrder) {
        this.context = Objects.requireNonNull(context);
        this.shouldTraverseFeature = Objects.requireNonNullElse(shouldTraverseFeature, (parent, feature) -> true);
        this.shouldIncludeFeatureChain = Objects.requireNonNullElse(shouldIncludeFeatureChain, (root, chain) -> true);
        this.membershipOrder = Objects.requireNonNull(membershipOrder);
    }

    /**
     * Computes the stream described by {@link MetamodelQueryElementService#streamFeatureChains}.
     *
     * @return a sequential stream of selected feature chains
     */
    public Stream<List<Feature>> compute() {
        return StreamSupport.stream(new Traversal(this.context, this.shouldTraverseFeature, this.shouldIncludeFeatureChain, this.membershipOrder), false);
    }

    /**
     * Keeps the state of a single sequential traversal without retaining previously emitted chains.
     *
     * @author Arthur Daussy
     */
    private static final class Traversal extends AbstractSpliterator<List<Feature>> {

        /**
         * Root accessing context; its memberships are discovered only when traversal starts.
         */
        private final Type context;

        /**
         * Accepts a candidate and its branch before chain selection.
         */
        private final BiPredicate<Type, Feature> shouldTraverseFeature;

        /**
         * Selects whether the current path is emitted, without pruning descendants.
         */
        private final BiPredicate<Type, List<Feature>> shouldIncludeFeatureChain;

        private final BiFunction<Type, List<FeatureMembership>, List<FeatureMembership>> membershipOrder;

        /**
         * Active contexts, with the deepest context on top and each ancestor's remaining memberships below it.
         */
        private final Deque<Frame> frames = new ArrayDeque<>();

        /**
         * Identity counts of contexts and their feature types in the active branch, including repeated contexts.
         */
        private final Map<Type, Integer> activeTypes = new IdentityHashMap<>();

        /**
         * Mutable path from the root to the current candidate; emitted chains are independent snapshots of it.
         */
        private final List<Feature> path = new ArrayList<>();

        /**
         * Distinguishes an unstarted traversal from an exhausted traversal, both of which have an empty frame stack.
         */
        private boolean initialized;

        /**
         * The last segment needs child discovery, or removal at a recursion boundary, before visiting its siblings.
         */
        private boolean expandLastFeature;

        private Traversal(Type context, BiPredicate<Type, Feature> shouldTraverseFeature, BiPredicate<Type, List<Feature>> shouldIncludeFeatureChain,
                BiFunction<Type, List<FeatureMembership>, List<FeatureMembership>> membershipOrder) {
            // The number of selected chains is unknown without traversing the model; emitted chains are ordered and non-null.
            super(Long.MAX_VALUE, Spliterator.ORDERED | Spliterator.NONNULL);
            this.context = Objects.requireNonNull(context);
            this.shouldTraverseFeature = Objects.requireNonNull(shouldTraverseFeature);
            this.shouldIncludeFeatureChain = Objects.requireNonNull(shouldIncludeFeatureChain);
            this.membershipOrder = Objects.requireNonNull(membershipOrder);
        }

        @Override
        public boolean tryAdvance(Consumer<? super List<Feature>> action) {
            Objects.requireNonNull(action);
            if (!this.initialized) {
                // Bind to the model on the first demand, rather than when creating the stream.
                this.tryPushContext(this.context);
                this.initialized = true;
            }
            while (!this.frames.isEmpty()) {
                if (this.expandLastFeature) {
                    // Defer child discovery until another result is requested, so limit does not expand unused paths.
                    if (!this.tryPushContext(this.path.getLast())) {
                        // A repeated active context remains visible without restarting its expansion.
                        this.path.removeLast();
                    }
                    this.expandLastFeature = false;
                }
                Frame frame = this.frames.peek();
                if (!frame.memberships().hasNext()) {
                    // This context is exhausted: restore the parent path before visiting its remaining siblings.
                    this.popContext();
                    if (!this.path.isEmpty()) {
                        this.path.removeLast();
                    }
                } else {
                    Feature feature = frame.memberships().next().getOwnedMemberFeature();
                    // A traversal rejection skips both this result and all descendants of this occurrence.
                    if (feature != null && this.shouldTraverseFeature.test(frame.context(), feature)) {
                        this.path.add(feature);
                        this.expandLastFeature = true;
                        List<Feature> chain = List.copyOf(this.path);
                        if (this.shouldIncludeFeatureChain.test(this.context, chain)) {
                            // One successful call emits exactly one independent chain, then preserves the resume state.
                            action.accept(chain);
                            return true;
                        }
                        // Chain rejection emits nothing, but the next iteration still explores this feature's children.
                    }
                }
            }
            // No remaining context means exhaustion; subsequent calls must also return false without emitting anything.
            return false;
        }

        private boolean tryPushContext(Type accessingContext) {
            Set<Type> types = Collections.newSetFromMap(new IdentityHashMap<>());
            types.add(accessingContext);
            if (accessingContext instanceof Feature feature) {
                types.addAll(feature.getType());
            }
            boolean repeated = types.stream().anyMatch(this.activeTypes::containsKey);
            boolean cycleEncountered = !this.frames.isEmpty() && this.frames.peek().cycleEncountered();
            boolean inheritedExpansionBlocked = repeated && cycleEncountered;
            if (inheritedExpansionBlocked && this.frames.stream().anyMatch(frame -> frame.context() == accessingContext)) {
                return false;
            }
            // A new usage can own finite content even when its type has already reached the recursion boundary.
            Stream<FeatureMembership> filteredMemberships = accessingContext.getFeatureMembership().stream()
                    .filter(membership -> !inheritedExpansionBlocked || membership.getOwningType() == accessingContext);
            Iterator<FeatureMembership> memberships;
            if (this.membershipOrder == DEFAULT_MEMBERSHIP_ORDER) {
                memberships = filteredMemberships.iterator();
            } else {
                memberships = this.membershipOrder.apply(accessingContext, filteredMemberships.toList()).iterator();
            }
            types.forEach(type -> this.activeTypes.merge(type, 1, Integer::sum));
            // Propagate the cycle state through new contexts so a local detour cannot restart recursion.
            this.frames.push(new Frame(accessingContext, memberships, types, repeated || cycleEncountered));
            return true;
        }

        private void popContext() {
            this.frames.pop().types().forEach(type -> {
                int remaining = this.activeTypes.get(type) - 1;
                if (remaining == 0) {
                    this.activeTypes.remove(type);
                } else {
                    this.activeTypes.put(type, remaining);
                }
            });
        }
    }

    /**
     * Retains one context's remaining memberships and whether a cycle has already been encountered in its branch.
     *
     * @author Arthur Daussy
     */
    private record Frame(Type context, Iterator<FeatureMembership> memberships, Set<Type> types, boolean cycleEncountered) {
    }
}
