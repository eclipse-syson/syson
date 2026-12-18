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
package org.eclipse.syson.table.configurations.view.services;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.Import;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.MembershipImport;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.NamespaceImport;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.VisibilityKind;
import org.eclipse.syson.sysml.metamodel.helper.MembershipComputer;
import org.eclipse.syson.sysml.metamodel.helper.NameConflictingFilter;
import org.eclipse.syson.sysml.metamodel.services.NonStandardLibraryFeaturePredicate;

/**
 * Places effective siblings at the earliest inherited declaration they redefine.
 *
 * @author Jerome Gout
 */
public final class CTVFeatureMembershipOrder {

    /**
     * Shared sorting key placing declarations without an inherited position after inherited declarations.
     */
    private static final int[] NO_INHERITED_POSITION = { Integer.MAX_VALUE };

    /**
     * Creates a feature membership ordering service.
     */
    public CTVFeatureMembershipOrder() {
        // Nothing to initialize.
    }

    /**
     * Orders effective siblings by their inherited declaration positions, allowing local redefinitions to retain
     * their sources' positions. Later positions distinguish branches redefining a common ancestor. Memberships
     * with equal sorting keys retain their input order, including new local declarations without inherited positions.
     * The supplied list and model are not modified.
     *
     * @param context
     *            the accessing type whose inherited declarations provide the sibling positions
     * @param effectiveMemberships
     *            the non-null effective siblings to order; hidden source memberships are not restored
     * @return the supplied list when no sorting is needed, otherwise an immutable ordered list
     */
    public List<FeatureMembership> order(Type context, List<FeatureMembership> effectiveMemberships) {
        List<FeatureMembership> orderedMemberships = effectiveMemberships;
        if (effectiveMemberships.size() > 1) {
            Map<Feature, Integer> positions = this.getInheritedPositions(context);
            if (!positions.isEmpty()) {
                Map<FeatureMembership, int[]> effectivePositions = new IdentityHashMap<>();
                for (FeatureMembership membership : effectiveMemberships) {
                    effectivePositions.put(membership, this.getPositions(membership.getOwnedMemberFeature(), positions));
                }
                // Later declarations distinguish branches that redefine a common ancestor. A replacement has the
                // same inherited positions as its source. Stable sorting keeps the order of new local declarations.
                orderedMemberships = effectiveMemberships.stream()
                        .sorted((first, second) -> Arrays.compare(effectivePositions.get(first), effectivePositions.get(second)))
                        .toList();
            }
        }
        return orderedMemberships;
    }

    /**
     * Assigns consecutive positions to inherited model features, retaining the first occurrence of each feature.
     * Features are compared by identity and standard-library features do not receive positions.
     *
     * @param context
     *            the type whose inherited declaration candidates are inspected
     * @return a new identity map from features to their zero-based declaration positions
     */
    private Map<Feature, Integer> getInheritedPositions(Type context) {
        Map<Feature, Integer> positions = new IdentityHashMap<>();
        NonStandardLibraryFeaturePredicate isModelFeature = new NonStandardLibraryFeaturePredicate();
        for (Membership membership : new DeclarationOrderComputer().inheritedMemberships(context)) {
            if (membership instanceof FeatureMembership featureMembership) {
                Feature feature = featureMembership.getOwnedMemberFeature();
                if (feature != null && isModelFeature.test(context, feature)) {
                    positions.putIfAbsent(feature, positions.size());
                }
            }
        }
        return positions;
    }

    /**
     * Builds a lexicographic sorting key from the known inherited positions of a feature and its redefinition
     * closure. A feature without owned redefinitions uses only its own position. For a redefinition, all known
     * positions in the closure are sorted so the earliest source determines its primary position.
     *
     * @param feature
     *            the effective feature to position, possibly {@code null}
     * @param positions
     *            the inherited declaration positions indexed by feature identity
     * @return the sorted positions, or the shared {@link #NO_INHERITED_POSITION} key when none is known;
     *         callers must not modify the returned array
     */
    private int[] getPositions(Feature feature, Map<Feature, Integer> positions) {
        int[] inheritedPositions = NO_INHERITED_POSITION;
        if (feature != null && feature.getOwnedRedefinition().isEmpty()) {
            Integer position = positions.get(feature);
            if (position != null) {
                inheritedPositions = new int[] { position };
            }
        } else if (feature != null) {
            int[] sourcePositions = feature.allRedefinedFeatures().stream().map(positions::get)
                    .filter(Objects::nonNull).mapToInt(Integer::intValue).sorted().toArray();
            if (sourcePositions.length > 0) {
                inheritedPositions = sourcePositions;
            }
        }
        return inheritedPositions;
    }

    /**
     * Collects ancestor declarations before more specific declarations, retaining sources hidden by redefinition.
     * These candidates only position effective table rows; they do not determine which rows are visible. Hidden
     * declarations remain position anchors, while recursive import expansion follows effective visibility rules.
     * Each instance maintains the visited namespaces for one computation across inheritance and import paths.
     *
     * @author Jerome Gout
     */
    private static final class DeclarationOrderComputer {

        /**
         * Namespaces already encountered in this computation, preventing cycles and repeated expansion across paths.
         */
        private final Set<Element> visited = new HashSet<>();

        /**
         * Collects declaration candidates exposed by a namespace or membership import, honoring its recursive and
         * import-all flags. A membership import includes its target before any imported namespace contents.
         * Traversed namespaces are recorded in {@link #visited}.
         *
         * @param ownedImport
         *            the import whose target and flags determine the candidates
         * @return the imported candidates, or an empty list for an unresolved or unsupported import
         */
        private List<Membership> importedMemberships(Import ownedImport) {
            List<Membership> memberships = new BasicEList<>();
            if (ownedImport instanceof NamespaceImport namespaceImport) {
                Namespace namespace = namespaceImport.getImportedNamespace();
                if (namespace != null) {
                    memberships.addAll(this.visibleMemberships(namespace, namespaceImport.isIsRecursive(), namespaceImport.isIsImportAll(), false));
                }
            } else if (ownedImport instanceof MembershipImport membershipImport) {
                Membership membership = membershipImport.getImportedMembership();
                if (membership != null) {
                    Element member = membership.getMemberElement();
                    if (member != null) {
                        if (!membershipImport.isIsRecursive() || !(member instanceof Namespace)) {
                            memberships.add(membership);
                        } else if (member instanceof Namespace namespace && !this.visited.contains(namespace)) {
                            memberships.add(membership);
                            memberships.addAll(this.visibleMemberships(namespace, true, membershipImport.isIsImportAll(), false));
                        }
                    }
                }
            }
            return memberships;
        }

        /**
         * Collects non-private declaration candidates from the conjugated original type, then from general types
         * in specialization order. Ancestor declarations precede more specific declarations, and sources hidden
         * by redefinition remain available as position anchors. The type and traversed ancestors are recorded in
         * {@link #visited}.
         *
         * @param type
         *            the type whose inherited candidates are collected
         * @return the non-private inherited candidates, retaining sources hidden by redefinition
         */
        private List<Membership> inheritedMemberships(Type type) {
            this.visited.add(type);
            List<Membership> candidates = new ArrayList<>();
            Conjugation conjugator = type.getOwnedConjugator();
            if (conjugator != null) {
                Type original = conjugator.getOriginalType();
                if (original != null) {
                    candidates.addAll(this.visibleMemberships(original, false, true, true));
                }
            }
            for (Specialization specialization : type.getOwnedSpecialization()) {
                Type general = specialization.getGeneral();
                if (general != null) {
                    candidates.addAll(this.visibleMemberships(general, false, true, true));
                }
            }
            List<Membership> inherited = new BasicEList<>();
            candidates.stream()
                    .filter(membership -> membership.getVisibility() != VisibilityKind.PRIVATE)
                    .forEach(inherited::add);
            return inherited;
        }

        /**
         * Collects position anchors from ancestors before owned and imported declarations. Import name conflicts
         * are filtered against owned declarations and earlier imports. Hidden inherited declarations remain anchors,
         * but only effectively visible namespace members expose descendants during recursive expansion.
         * The namespace and all traversed namespaces are recorded in {@link #visited}.
         *
         * @param namespace
         *            the namespace to inspect, skipped if already visited
         * @param recursive
         *            whether to append descendants of effectively visible namespace members recursively
         * @param includeAll
         *            whether to include non-public owned memberships and imports, and protected inherited memberships;
         *            private inherited memberships are always excluded
         * @param includeProtectedInherited
         *            whether to include protected inherited memberships when {@code includeAll} is {@code false};
         *            this does not expose protected owned memberships or imports
         * @return the declaration candidates in ancestor-first order, followed by recursive descendants when requested,
         *         or an empty list if the namespace has already been visited
         */
        private List<Membership> visibleMemberships(Namespace namespace, boolean recursive, boolean includeAll, boolean includeProtectedInherited) {
            if (!this.visited.add(namespace)) {
                return List.of();
            }
            // Assign ancestor positions before a direct import can mark a shared source as visited.
            // A local replacement of this namespace must reuse the positions computed for the original namespace.
            List<Membership> inherited = List.of();
            if (namespace instanceof Type type) {
                inherited = this.inheritedMemberships(type).stream()
                        .filter(membership -> includeAll || membership.getVisibility() == VisibilityKind.PUBLIC
                                || (includeProtectedInherited && membership.getVisibility() == VisibilityKind.PROTECTED))
                        .toList();
            }
            List<Membership> directMemberships = new ArrayList<>();
            namespace.getOwnedMembership().stream()
                    .filter(membership -> includeAll || membership.getVisibility() == VisibilityKind.PUBLIC)
                    .forEach(directMemberships::add);
            List<Import> ownedImports = namespace.getOwnedImport();
            if (!ownedImports.isEmpty()) {
                NameConflictingFilter nameFilter = new NameConflictingFilter();
                nameFilter.fillUsedNames(directMemberships);
                ownedImports.stream()
                        .filter(ownedImport -> includeAll || ownedImport.getVisibility() == VisibilityKind.PUBLIC)
                        .flatMap(ownedImport -> this.importedMemberships(ownedImport).stream())
                        .filter(nameFilter)
                        .forEach(directMemberships::add);
            }
            directMemberships.addAll(0, inherited);
            List<Membership> visible = new BasicEList<>(directMemberships);
            if (recursive) {
                List<Membership> descendants = new ArrayList<>();
                // Hidden declarations remain position anchors, but only effectively visible branches may expose descendants.
                List<Membership> effectiveMemberships = new MembershipComputer<>(namespace, new BasicEList<>())
                        .visibleMemberships(false, includeAll, includeProtectedInherited);
                for (Membership membership : effectiveMemberships) {
                    if (membership.getMemberElement() instanceof Namespace nestedNamespace) {
                        descendants.addAll(this.visibleMemberships(nestedNamespace, true, includeAll, includeProtectedInherited));
                    }
                }
                visible.addAll(descendants);
            }
            return visible;
        }
    }
}
