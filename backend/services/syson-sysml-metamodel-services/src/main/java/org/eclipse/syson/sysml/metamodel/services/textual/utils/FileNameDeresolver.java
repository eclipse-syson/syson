/*******************************************************************************
 * Copyright (c) 2024, 2026 Obeo.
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
package org.eclipse.syson.sysml.metamodel.services.textual.utils;

import static java.util.stream.Collectors.joining;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureChainExpression;
import org.eclipse.syson.sysml.FeatureChaining;
import org.eclipse.syson.sysml.Import;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.MembershipImport;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.NamespaceImport;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.VisibilityKind;
import org.eclipse.syson.sysml.metamodel.helper.DeresolvingNamespaceProvider;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.metamodel.helper.MembershipComputer;
import org.eclipse.syson.sysml.metamodel.helper.NameHelper;
import org.eclipse.syson.sysml.util.NonResolvingReads;

/**
 * Object in charge of converting an Element to a resolvable qualified name depending on its context. This class tries
 * its best to find the shortest resolvable name. Candidate names are built from the memberships that designate the
 * target and its namespaces, then checked by looking each segment up in its scope, so that no scope is listed whole:
 * a scope importing a library package would otherwise list the whole package. Be aware that this element keeps
 * caches of these lookups. It should be used on a static model, discard this object if the model changes.
 *
 * @author Arthur Daussy
 */
public class FileNameDeresolver implements INameDeresolver {

    /**
     * The visible memberships with a given name in each namespace, for each way of seeing it: from a scope, an import or
     * a subtype. An import of a library package thus looks a name up in the package once for all importing scopes.
     */
    private final Map<NameKey, List<Membership>> namedCache = new HashMap<>();

    /** The depth of each lookup in progress: a lookup reached again through an import or specialization cycle. */
    private final Map<NameKey, Integer> activeLookups = new HashMap<>();

    /**
     * The results of lookups that cut a cycle back to a lookup still in progress. They miss what that lookup finds, so
     * they serve only until it completes, which keeps cyclic imports from being explored again for every path.
     */
    private final Map<NameKey, PartialLookup> partialLookups = new HashMap<>();

    /** The depth of the shallowest lookup in progress that the current lookup cut a cycle back to. */
    private int shallowestCycleCut = Integer.MAX_VALUE;

    /**
     * The alias whose target is being named, if any: the linker does not resolve the target of an alias through the
     * alias itself, so {@code alias Torque for Torque;} names nothing.
     */
    private Membership namingMembership;

    /** The owned memberships of each namespace by name, shared by all the scopes that import or inherit them. */
    private final Map<Namespace, Map<String, List<Membership>>> ownedByName = new IdentityHashMap<>();

    /** The imports of each namespace: they are derived by scanning all its owned relationships. */
    private final Map<Namespace, List<Import>> ownedImports = new IdentityHashMap<>();

    /** The direct supertypes of each type: they are derived through implicit specializations, which costs much. */
    private final Map<Type, List<Type>> generalsCache = new IdentityHashMap<>();

    /** The short name and name of each membership: naming an unnamed feature goes through its redefinitions. */
    private final Map<Membership, List<String>> namesByMembership = new IdentityHashMap<>();

    /** The owning memberships and aliases of the elements of each path. */
    private final Map<Set<Element>, List<Membership>> pathCandidatesCache = new IdentityHashMap<>();

    /**
     * Shares paths between scopes with the same private visibility and no conflicting path identifiers. A scope
     * that shadows any possible first segment gets its own cache entry.
     */
    private final Map<DeresolutionKey, String> deresolvedNamesCache = new HashMap<>();

    /**
     * Keeps a cache of the qualified name of each target element.
     */
    private final Map<Element, String> qualifiedNameCache = new IdentityHashMap<>();

    /** Target and namespace identities that can contribute a path to each element in this static model. */
    private final Map<Element, Set<Element>> pathElementsCache = new IdentityHashMap<>();

    /** First-segment checks depend on scope and identifier, not on the remaining qualified path. */
    private final Map<ShadowingKey, Boolean> shadowingCache = new HashMap<>();

    private final DeresolvingNamespaceProvider deresolvingNamespaceProvider = new DeresolvingNamespaceProvider();

    /**
     * Returns a resolvable name, preserving the lexical path for import and expose declarations so they cannot
     * shorten their own targets through the visibility they introduce.
     *
     * @param element the referenced element
     * @param context the referencing element
     * @return the referenced name, or {@code null} when the element is null
     */
    @Override
    public String getDeresolvedName(Element element, Element context) {

        if (element == null) {
            return null;
        }

        // The supertypes a redefinition is looked up in may be proxies, which the export does not resolve.
        List<Namespace> deresolvingNamespaces = this.deresolvingNamespaceProvider.getDeresolvingNamespaces(context).stream()
                .map(namespace -> NonResolvingReads.loaded(namespace, context))
                .toList();

        if (context instanceof Membership alias && !(context instanceof OwningMembership)) {
            this.namingMembership = alias;
        }
        try {
            return this.getDeresolvedName(element, context, deresolvingNamespaces);
        } finally {
            this.namingMembership = null;
        }
    }

    /** Names the element in the deresolving namespaces of its context, once the alias being named is known. */
    private String getDeresolvedName(Element element, Element context, List<Namespace> deresolvingNamespaces) {
        final String qualifiedName;
        if (context instanceof Import declaration) {
            qualifiedName = this.getImportQualifiedName(element, declaration);
        } else if (deresolvingNamespaces.isEmpty()) {
            qualifiedName = this.getQualifiedName(element);
        } else if (this.isNavigatedSegment(context)) {
            qualifiedName = this.getNavigatedSegmentName(element, deresolvingNamespaces.get(0));
        } else {

            List<String> qualifiedNames = new ArrayList<>();
            for (Namespace deresolvingNamespace : deresolvingNamespaces) {

                // Check if resolving the direct identifier works (declaredShortName or declaredName)
                String directIdentifier = this.getResolvableDirectIdentifier(element, deresolvingNamespace, deresolvingNamespace);
                if (directIdentifier != null) {
                    qualifiedNames.add(directIdentifier);
                } else {
                    // If not, use a more complex computation
                    // A namespace can be reached through its owning membership or a differently named alias.
                    Set<Element> pathElements = this.getPathElements(element);
                    String computedQualifiedName = this.deresolve(element, deresolvingNamespace, deresolvingNamespace, pathElements);
                    if (computedQualifiedName != null && !computedQualifiedName.isBlank()) {
                        qualifiedNames.add(computedQualifiedName);
                    }
                }
            }
            qualifiedName = qualifiedNames.stream().min(Comparator.comparingInt(String::length)).orElseGet(() -> this.getQualifiedName(element));
        }
        return qualifiedName;
    }

    /**
     * Tells whether a reference names a member of the feature before it, as a segment after the first of a feature
     * chain or the target of a feature chain expression: its name is looked up in that feature, never in the enclosing
     * scopes of the reference.
     */
    private boolean isNavigatedSegment(Element context) {
        boolean navigated = false;
        if (context instanceof FeatureChaining chaining && chaining.getFeatureChained() != null) {
            navigated = chaining.getFeatureChained().getOwnedFeatureChaining().indexOf(chaining) > 0;
        } else if (context instanceof Membership membership && !(context instanceof OwningMembership)) {
            navigated = membership.getMembershipOwningNamespace() instanceof FeatureChainExpression;
        }
        return navigated;
    }

    /**
     * Names a segment navigated from the feature before it by a path that this feature resolves to the target, such
     * as {@code nested::val} in {@code a.nested::val}. When no such path is found, the target's simple name is written
     * if the feature binds that name to nothing else: SysON does not derive every supertype the linker follows, such
     * as the library message type that {@code sourceEvent} in {@code sendSensedSpeed.sourceEvent} comes from. Otherwise
     * the qualified name is written: it does not resolve, so reading the text back reports the reference instead of
     * binding it to another feature.
     */
    private String getNavigatedSegmentName(Element element, Namespace navigatedFeature) {
        String name = this.getResolvableDirectIdentifier(element, navigatedFeature, navigatedFeature);
        if (name == null) {
            name = this.getVisibleRelativeName(element, navigatedFeature, navigatedFeature, this.getPathElements(element)).orElse(null);
        }
        if (name == null) {
            String simpleName = this.getElementName(element);
            if (simpleName != null && !simpleName.isBlank() && this.getFirstNamed(navigatedFeature, true, simpleName).isEmpty()) {
                name = new NameHelper().toPrintableName(simpleName);
            } else {
                name = this.getQualifiedName(element);
            }
        }
        return name;
    }

    /**
     * Names an import or expose target without using the visibility that the importing namespace's imports introduce,
     * since an import cannot make its own target visible. The lexical path relative to the common containing namespace
     * is kept when each of its segments is visible from the importing namespace. Otherwise, as for a target exposed only
     * through a public alias of a private package, the target is named through visible memberships, ownership and
     * aliases alike.
     *
     * @param element the imported or exposed element
     * @param context the import or expose declaration
     * @return the lexical name relative to the common namespace when it is visible, else a visible path, else the
     *         lexical name
     */
    private String getImportQualifiedName(Element element, Import context) {
        Membership membership = null;
        if (element instanceof Membership externalMembership) {
            membership = externalMembership;
        } else if (context instanceof MembershipImport declaration) {
            membership = declaration.getImportedMembership();
        }
        if (membership != null && membership.eClass() == SysmlPackage.eINSTANCE.getMembership()) {
            // An import introduces this specific alias, even if several memberships designate the same element.
            String alias = Objects.toString(membership.getMemberName(), membership.getMemberShortName());
            if (alias != null && !alias.isBlank()) {
                String prefix = this.getImportPath(this.getOwningNamespaceFromContainment(membership), context);
                return Stream.of(prefix, new NameHelper().toPrintableName(alias, true))
                        .filter(segment -> !segment.isBlank()).collect(joining("::"));
            }
        }
        return this.getImportPath(element, context);
    }

    /** Finds an accessible path to an import target before the import itself takes effect. */
    private String getImportPath(Element element, Element context) {
        if (element == null) {
            return "";
        }
        Namespace commonAncestor = EMFUtils.getLeastCommonContainer(Namespace.class, element, context);
        Namespace importingNamespace = this.getOwningNamespaceFromContainment(context);
        String qualifiedName = this.getLexicalImportName(element, commonAncestor);
        if (importingNamespace != null && !this.isLexicalPathVisible(element, commonAncestor, importingNamespace)) {
            String visiblePath = this.getImportVisiblePath(element, importingNamespace);
            if (visiblePath != null && !visiblePath.isBlank()) {
                qualifiedName = visiblePath;
            }
        }
        return qualifiedName;
    }

    /** Escapes each containment segment below the common namespace, the whole containment path when there is none. */
    private String getLexicalImportName(Element element, Namespace commonAncestor) {
        List<String> names = new ArrayList<>();
        Element current = element;
        while (current != null && current != commonAncestor) {
            String name = this.getPrintableElementName(current);
            if (!name.isBlank()) {
                names.add(name);
            }
            current = this.getOwningNamespaceFromContainment(current);
        }
        return String.join("::", names.reversed());
    }

    /**
     * Tells whether each lexical segment below the common namespace is visible from the importing namespace: a segment
     * owned through a non-public membership is visible only from inside its owning namespace.
     */
    private boolean isLexicalPathVisible(Element element, Namespace commonAncestor, Namespace importingNamespace) {
        boolean visible = true;
        Element current = element;
        while (visible && current != null && current != commonAncestor) {
            Namespace owner = this.getOwningNamespaceFromContainment(current);
            if (current.eContainer() instanceof Membership membership && membership.getVisibility() != VisibilityKind.PUBLIC) {
                visible = owner != null && this.isContainerOrIdentity(owner, importingNamespace);
            }
            current = owner;
        }
        return visible;
    }

    /**
     * Searches a visible path for an import target. In the importing namespace only owned memberships are followed,
     * never its imports; outer namespaces are searched as for any other reference.
     */
    private String getImportVisiblePath(Element element, Namespace importingNamespace) {
        Set<Element> pathElements = this.getPathElements(element);
        return importingNamespace.getOwnedMembership().stream()
                .filter(membership -> pathElements.contains(this.memberElement(membership)))
                .map(membership -> this.buildRelativeQualifiedName(element, importingNamespace, membership, importingNamespace, pathElements))
                .filter(name -> name != null && !name.isBlank())
                .min(Comparator.comparing(String::length))
                .orElseGet(() -> this.deresolveFromOuterScope(element, importingNamespace, pathElements));
    }

    /** Continues an import target search in the enclosing namespaces; empty when the importing namespace is a root. */
    private String deresolveFromOuterScope(Element element, Namespace importingNamespace, Set<Element> pathElements) {
        String name = "";
        Namespace outer = this.getOwningNamespaceFromContainment(importingNamespace);
        if (outer != null) {
            name = this.deresolve(element, importingNamespace, outer, pathElements);
        }
        return name;
    }

    /**
     * Returns the full printable qualified name used as the deresolution fallback.
     *
     * @param e
     *         the element to name
     * @return the qualified name, or an empty string
     */
    private String getQualifiedName(Element e) {
        if (e == null) {
            return "";
        }
        return this.qualifiedNameCache.computeIfAbsent(e, key -> Objects.toString(key.getQualifiedName(), ""));
    }

    /**
     * Finds the owning namespace from the containment tree when the derived owning namespace is unavailable.
     *
     * @param element
     *         the element for which an owning namespace is needed
     * @return the first namespace found in the containment tree, or {@code null}
     */
    private Namespace getOwningNamespaceFromContainment(Element element) {
        EObject container = element.eContainer();
        while (container != null && !(container instanceof Namespace)) {
            container = container.eContainer();
        }
        Namespace namespace = null;
        if (container instanceof Namespace containerNamespace) {
            namespace = containerNamespace;
        }
        return namespace;
    }

    /**
     * Finds the namespaces that can expose the target through ownership or alias memberships. Following incoming
     * memberships also includes facades outside the target's containment tree without enumerating qualified names.
     */
    private Set<Element> getPathElements(Element element) {
        return this.pathElementsCache.computeIfAbsent(element, this::collectPathElements);
    }

    /** Collects lexical owners and incoming aliases from the available cross-reference index. */
    private Set<Element> collectPathElements(Element element) {
        // Insertion order keeps the choice between equally long names stable from one run to the next.
        Set<Element> pathElements = new LinkedHashSet<>();
        List<Element> pending = new ArrayList<>(List.of(element));
        while (!pending.isEmpty()) {
            Element current = pending.removeLast();
            if (pathElements.add(current)) {
                Namespace owner = this.getOwningNamespaceFromContainment(current);
                if (owner != null) {
                    pending.add(owner);
                }
                this.getAliases(current)
                        .map(this::getOwningNamespaceFromContainment)
                        .filter(namespace -> namespace != null)
                        .forEach(pending::add);
            }
        }
        return pathElements;
    }

    /**
     * Finds the aliases of an element in the available cross-reference index. Unnamed memberships, such as those of
     * the expressions referencing the element, cannot be part of a name: following them would make every usage of a
     * unit a candidate path to that unit.
     */
    private Stream<Membership> getAliases(Element element) {
        return EMFUtils.getAdapter(element, ECrossReferenceAdapter.class).stream()
                .flatMap(index -> index.getInverseReferences(element, SysmlPackage.eINSTANCE.getMembership_MemberElement(), false).stream())
                .map(setting -> (Membership) setting.getEObject())
                .filter(membership -> !this.getNames(membership).isEmpty());
    }

    /**
     * Deresolve the name of the given element.
     *
     * @param element
     *         the element to deresolve.
     * @param sourceNamespace
     *         the original owning namespace of the element
     * @param deresolvingNamespace
     *         the current namespace used to deresolved the name of the element
     * @param pathElements
     *         the target and the namespaces that can expose it through ownership or aliases
     * @return a name
     */
    private String deresolve(Element element, Namespace sourceNamespace, Namespace deresolvingNamespace, Set<Element> pathElements) {
        final String qualifiedName;
        if (deresolvingNamespace == null) {
            qualifiedName = this.getQualifiedName(element);
        } else {
            DeresolutionKey searchKey = this.deresolutionKey(element, sourceNamespace, deresolvingNamespace, pathElements);
            String cacheValue = this.deresolvedNamesCache.get(searchKey);
            if (cacheValue != null) {
                qualifiedName = cacheValue;
            } else {
                String directIdentifier = this.getResolvableDirectIdentifier(element, deresolvingNamespace, sourceNamespace);
                if (directIdentifier != null) {
                    this.deresolvedNamesCache.put(searchKey, directIdentifier);
                    return directIdentifier;
                }
                Optional<String> relativeQualifiedName = this.getVisibleRelativeName(element, sourceNamespace, deresolvingNamespace, pathElements);
                if (relativeQualifiedName.isPresent()) {
                    qualifiedName = relativeQualifiedName.get();
                } else {
                    // Query the parent namespace
                    qualifiedName = this.deresolve(element, sourceNamespace, deresolvingNamespace.getOwningNamespace(), pathElements);
                }

                if (qualifiedName != null) {
                    this.deresolvedNamesCache.put(searchKey, qualifiedName);
                }
            }
        }

        return qualifiedName;
    }

    /**
     * Returns the shortest path from a namespace to the element through the memberships visible in it, without
     * looking in its enclosing namespaces. When the namespace contains the source namespace, its private memberships
     * are visible too.
     */
    private Optional<String> getVisibleRelativeName(Element element, Namespace sourceNamespace, Namespace namespace, Set<Element> pathElements) {
        List<Membership> visibleMemberships = this.getPathMemberships(namespace, this.isContainerOrIdentity(namespace, sourceNamespace), pathElements);
        // Path construction shares the visible-membership caches and must remain sequential.
        return visibleMemberships.stream()
                .map(membership -> this.buildRelativeQualifiedName(element, namespace, membership, sourceNamespace, pathElements))
                .filter(name -> name != null && !name.isBlank())
                .min(Comparator.comparingInt(String::length));
    }

    /**
     * Shares a path only when private access and all possible first-segment bindings are equivalent. The closest
     * containing namespace on a possible target path determines private visibility throughout that path; other
     * scope differences matter only when a first segment is shadowed. The name found from a namespace may start with
     * a membership visible only further out, such as an import of an enclosing package: every membership that can start
     * a path to the target is checked, not only those visible in the namespace.
     */
    private DeresolutionKey deresolutionKey(Element element, Namespace sourceNamespace, Namespace namespace, Set<Element> pathElements) {
        Namespace privateScope = sourceNamespace;
        while (privateScope != null && !pathElements.contains(privateScope)) {
            privateScope = this.getOwningNamespaceFromContainment(privateScope);
        }
        Namespace shadowingScope = null;
        if (sourceNamespace != namespace) {
            boolean shadowed = this.getPathCandidates(pathElements).stream()
                    .anyMatch(membership -> this.getNames(membership).stream()
                            .anyMatch(identifier -> !identifier.isBlank() && !this.hasNoShadowingConflict(this.memberElement(membership), identifier, sourceNamespace, namespace)));
            if (shadowed) {
                shadowingScope = sourceNamespace;
            }
        }
        return new DeresolutionKey(element, namespace, privateScope, shadowingScope, this.namingMembership);
    }

    private boolean isContainerOrIdentity(Namespace ancestorObjectNamespace, Namespace namespace) {
        if (ancestorObjectNamespace == namespace) {
            return true;
        } else {
            return EcoreUtil.isAncestor(ancestorObjectNamespace, namespace);
        }
    }

    /**
     * Returns the first membership that a name designates in a scope, that is the first one with this name among the
     * visible memberships of the scope. The name is looked up through the owned memberships, imports and supertypes
     * of the scope, as {@link MembershipComputer#visibleMemberships(boolean, boolean, boolean)} would list them,
     * instead of listing the whole scope. The alias being named is not a candidate: it cannot designate its own target.
     *
     * @param namespace
     *            the scope
     * @param includePrivate
     *            whether private memberships are visible, as they are from the namespace itself or its contents
     * @param identifier
     *            the short name or name to look up
     * @return the first visible membership with that name, if any
     */
    private Optional<Membership> getFirstNamed(Namespace namespace, boolean includePrivate, String identifier) {
        return this.getNamed(namespace, includePrivate, true, identifier).stream()
                .filter(membership -> membership != this.namingMembership)
                .filter(membership -> this.memberElement(membership) != null)
                .filter(membership -> includePrivate || membership.getVisibility() != VisibilityKind.PRIVATE)
                .findFirst();
    }

    /**
     * Lists the visible memberships of a namespace that have a given name, in visibility order: owned memberships,
     * then imported ones, then inherited ones. An owned membership thus hides the imported ones with the same name.
     * A lookup reached again through an import or specialization cycle contributes nothing.
     */
    private List<Membership> getNamed(Namespace namespace, boolean includeAll, boolean includeProtectedInherited, String identifier) {
        NameKey key = new NameKey(namespace, includeAll, includeProtectedInherited, identifier);
        List<Membership> named = this.namedCache.get(key);
        if (named == null) {
            PartialLookup partial = this.partialLookups.get(key);
            Integer activeDepth = this.activeLookups.get(key);
            if (partial != null) {
                this.shallowestCycleCut = Math.min(this.shallowestCycleCut, partial.cycleCut());
                named = partial.memberships();
            } else if (activeDepth != null) {
                // The lookup in progress lists what this path would bring.
                this.shallowestCycleCut = Math.min(this.shallowestCycleCut, activeDepth);
                named = List.of();
            } else {
                named = this.lookUpNamed(key);
            }
        }
        return named;
    }

    /**
     * Looks a name up in a namespace. The result is cached unless it cut a cycle back to an enclosing lookup still in
     * progress: it then misses what that lookup finds, and serves only until that lookup completes.
     */
    private List<Membership> lookUpNamed(NameKey key) {
        int depth = this.activeLookups.size();
        int enclosingCycleCut = this.shallowestCycleCut;
        this.shallowestCycleCut = Integer.MAX_VALUE;
        this.activeLookups.put(key, depth);
        // Import and inheritance diamonds reach a membership by several paths: it is listed once, where first found.
        Set<Membership> found = new LinkedHashSet<>();
        try {
            this.getOwnedByName(key.namespace()).getOrDefault(key.identifier(), List.of()).stream()
                    .filter(membership -> key.includeAll() || membership.getVisibility() == VisibilityKind.PUBLIC)
                    .forEach(found::add);
            this.ownedImports.computeIfAbsent(key.namespace(), Namespace::getOwnedImport).stream()
                    .filter(anImport -> key.includeAll() || anImport.getVisibility() == VisibilityKind.PUBLIC)
                    .flatMap(anImport -> this.getImported(anImport, key.identifier()).stream())
                    .forEach(found::add);
            if (key.namespace() instanceof Type type) {
                this.getInherited(type, key.identifier()).stream()
                        .filter(membership -> key.includeAll() || membership.getVisibility() == VisibilityKind.PUBLIC
                                || key.includeProtectedInherited() && membership.getVisibility() == VisibilityKind.PROTECTED)
                        .forEach(found::add);
            }
        } finally {
            this.activeLookups.remove(key);
            this.partialLookups.values().removeIf(partial -> partial.cycleCut() >= depth);
        }
        List<Membership> named = List.copyOf(found);
        int cycleCut = this.shallowestCycleCut;
        if (cycleCut >= depth) {
            // Only cycles back to this lookup were cut: it lists what they would bring.
            this.namedCache.put(key, named);
            this.shallowestCycleCut = enclosingCycleCut;
        } else {
            this.partialLookups.put(key, new PartialLookup(named, cycleCut));
            this.shallowestCycleCut = Math.min(enclosingCycleCut, cycleCut);
        }
        return named;
    }

    /** Lists the memberships with a given name that an import brings. */
    private List<Membership> getImported(Import anImport, String identifier) {
        List<Membership> imported = new ArrayList<>();
        Namespace importedNamespace = null;
        if (anImport instanceof NamespaceImport namespaceImport) {
            importedNamespace = NonResolvingReads.loaded(namespaceImport.getImportedNamespace(), anImport);
        } else if (anImport instanceof MembershipImport membershipImport && membershipImport.getImportedMembership() != null) {
            Membership membership = NonResolvingReads.loaded(membershipImport.getImportedMembership(), anImport);
            if (this.getNames(membership).contains(identifier)) {
                imported.add(membership);
            }
            if (anImport.isIsRecursive() && this.memberElement(membership) instanceof Namespace memberNamespace) {
                importedNamespace = memberNamespace;
            }
        }
        if (importedNamespace != null && anImport.isIsRecursive()) {
            imported.addAll(this.getRecursivelyNamed(importedNamespace, anImport.isIsImportAll(), identifier));
        } else if (importedNamespace != null) {
            imported.addAll(this.getNamed(importedNamespace, anImport.isIsImportAll(), false, identifier));
        }
        return imported;
    }

    /**
     * Lists the memberships with a given name that a recursive import brings: those of the namespace, then those of
     * its owned namespaces, depth first, as the linker resolves them.
     */
    private List<Membership> getRecursivelyNamed(Namespace namespace, boolean importAll, String identifier) {
        List<Membership> named = new ArrayList<>(this.getNamed(namespace, importAll, false, identifier));
        // shortcut: aliases to namespaces are not followed, which keeps the walk acyclic; the linker follows them.
        namespace.getOwnedMembership().stream()
                .filter(OwningMembership.class::isInstance)
                .filter(membership -> importAll || membership.getVisibility() == VisibilityKind.PUBLIC)
                .map(Membership::getMemberElement)
                .filter(Namespace.class::isInstance)
                .forEach(child -> named.addAll(this.getRecursivelyNamed((Namespace) child, importAll, identifier)));
        return named;
    }

    /**
     * Lists the non-private memberships with a given name that a type inherits from its conjugated and specialized
     * types, without the features it redefines.
     */
    private List<Membership> getInherited(Type type, String identifier) {
        EList<Membership> candidates = new BasicEList<>();
        for (Type general : this.getGenerals(type)) {
            this.getNamed(general, true, true, identifier).stream()
                    .filter(membership -> membership.getVisibility() != VisibilityKind.PRIVATE)
                    .forEach(candidates::add);
        }
        if (candidates.isEmpty()) {
            // Most lookups find nothing, and finding the redefined features derives every owned feature's redefinitions.
            return candidates;
        }
        // shortcut: a feature redefined under another name is not removed; list all inherited memberships if this matters.
        return type.removeRedefinedFeatures(candidates);
    }

    /**
     * Returns the conjugated type, then the specialized types, of a type, and the last feature of a feature chain,
     * whose members the chain inherits as the linker resolves them (KerML 8.3.3.3.4): through {@code verify spec.req},
     * the members of {@code req}.
     */
    private List<Type> getGenerals(Type type) {
        return this.generalsCache.computeIfAbsent(type, key -> {
            List<Type> generals = new ArrayList<>();
            Conjugation conjugator = key.getOwnedConjugator();
            if (conjugator != null && conjugator.getOriginalType() != null) {
                generals.add(NonResolvingReads.loaded(conjugator.getOriginalType(), conjugator));
            }
            key.getOwnedSpecialization().stream()
                    .filter(specialization -> specialization.getGeneral() != null)
                    .map(specialization -> NonResolvingReads.loaded(specialization.getGeneral(), specialization))
                    .forEach(generals::add);
            if (key instanceof Feature feature && !feature.getChainingFeature().isEmpty()) {
                generals.add(feature.getChainingFeature().get(feature.getChainingFeature().size() - 1));
            }
            return generals;
        });
    }

    /** Groups the owned memberships of a namespace by short name and by name, keeping their order. */
    private Map<String, List<Membership>> getOwnedByName(Namespace namespace) {
        return this.ownedByName.computeIfAbsent(namespace, key -> {
            Map<String, List<Membership>> byName = new HashMap<>();
            for (Membership membership : key.getOwnedMembership()) {
                this.getNames(membership).forEach(name -> byName.computeIfAbsent(name, ignored -> new ArrayList<>()).add(membership));
            }
            return byName;
        });
    }

    /**
     * Returns the element a membership designates. The textual export reads the model without resolving proxies: the
     * target of an alias in another document is looked up in the loaded documents, as are supertypes and imports.
     */
    private Element memberElement(Membership membership) {
        return NonResolvingReads.loaded(membership.getMemberElement(), membership);
    }

    /** Returns the short name and name of a membership. */
    private List<String> getNames(Membership membership) {
        return this.namesByMembership.computeIfAbsent(membership, key -> Stream.of(key.getMemberShortName(), key.getMemberName())
                .filter(Objects::nonNull)
                .toList());
    }

    /**
     * Lists the memberships that can start a path in a scope: those designating a path element and bound first in
     * the scope to one of their names. They are taken from the path elements rather than from a listing of the scope.
     */
    private List<Membership> getPathMemberships(Namespace namespace, boolean includePrivate, Set<Element> pathElements) {
        return this.getPathCandidates(pathElements).stream()
                .filter(membership -> this.getNames(membership).stream()
                        .anyMatch(name -> !name.isBlank() && this.getFirstNamed(namespace, includePrivate, name)
                                .filter(visible -> this.memberElement(visible) == this.memberElement(membership)).isPresent()))
                .toList();
    }

    /** Returns the owning memberships and aliases of path elements. */
    private List<Membership> getPathCandidates(Set<Element> pathElements) {
        return this.pathCandidatesCache.computeIfAbsent(pathElements, elements -> elements.stream()
                .flatMap(element -> Stream.concat(Stream.of(element.eContainer()).filter(Membership.class::isInstance).map(Membership.class::cast),
                        this.getAliases(element)))
                .distinct()
                .toList());
    }

    /** Names the target through a visible first membership in the referencing scope. */
    private String buildRelativeQualifiedName(Element element, Namespace namespace, Membership membership, Namespace sourceNamespace, Set<Element> pathElements) {
        return this.buildVisiblePath(element, namespace, membership, sourceNamespace,
                pathElements, new HashSet<>(Set.of(namespace)));
    }

    /**
     * Tries to use the {@link Element#getDeclaredShortName()} or the {@link Element#getDeclaredName()} to access the targetElement
     *
     * @param targetElement
     *         the element to target
     * @param contextNamespace
     *         the namespace used to test the resolution of the identifier
     * @return an identifier or null if no direct resolvable identifier found.
     */
    private String getResolvableDirectIdentifier(Element targetElement, Namespace contextNamespace, Namespace sourceNamespace) {
        String identifier = null;
        String shortName = targetElement.getDeclaredShortName();
        if (shortName != null && !shortName.isBlank()) {
            if (this.isDirectlyVisibleIdentifier(targetElement, contextNamespace, sourceNamespace, shortName)) {
                identifier = shortName;
            }
        }

        if (identifier == null) {
            String declaredName = targetElement.getDeclaredName();
            if (declaredName != null && !declaredName.isBlank()) {
                if (this.isDirectlyVisibleIdentifier(targetElement, contextNamespace, sourceNamespace, declaredName)) {
                    identifier = declaredName;
                }
            }
        }

        if (identifier == null && targetElement.getDeclaredName() == null && targetElement.getDeclaredShortName() == null) {
            String effectiveName = targetElement.getName();
            if (effectiveName != null && !effectiveName.isBlank()) {
                if (this.isDirectlyVisibleIdentifier(targetElement, contextNamespace, sourceNamespace, effectiveName)) {
                    identifier = effectiveName;
                }
            }
        }

        if (identifier != null) {
            identifier = new NameHelper().toPrintableName(identifier);
        }
        return identifier;
    }

    /**
     * Checks whether the given identifier matches a membership that is textually visible from the current namespace.
     *
     * <p>
     * The direct-name fast path must consider private imports owned by the current namespace, because they are
     * directly usable inside that lexical scope. At the same time, it must still honor shadowing and distinguish
     * derived-name conflicts when matching the visible memberships.
     * </p>
     *
     * @param targetElement
     *         the element to resolve
     * @param contextNamespace
     *         the namespace in which the identifier is written
     * @param sourceNamespace
     *         the original lexical namespace in which the resulting identifier must also resolve without conflict
     * @param identifier
     *         the candidate direct identifier
     * @return {@code true} if the identifier directly denotes the target element in the given namespace
     */
    private boolean isDirectlyVisibleIdentifier(Element targetElement, Namespace contextNamespace, Namespace sourceNamespace, String identifier) {
        Optional<Membership> directlyVisibleMembership = this.getFirstNamed(contextNamespace, true, identifier)
                .filter(membership -> this.memberElement(membership) == targetElement);
        return directlyVisibleMembership.isPresent() && this.hasNoShadowingConflict(targetElement, identifier, sourceNamespace, contextNamespace);
    }

    /**
     * Checks that the candidate identifier is not shadowed by a conflicting visible membership in any lexical scope
     * between the source namespace and the namespace from which the shortcut is evaluated.
     *
     * @param targetElement
     *         the element targeted by the identifier
     * @param identifier
     *         the identifier being checked
     * @param sourceNamespace
     *         the original lexical namespace
     * @param contextNamespace
     *         the namespace from which the shortcut is evaluated
     * @return {@code true} if no intermediate scope introduces a conflicting visible membership
     */
    private boolean hasNoShadowingConflict(Element targetElement, String identifier, Namespace sourceNamespace, Namespace contextNamespace) {
        // The caller has already checked the first binding in the candidate's scope.
        if (sourceNamespace == contextNamespace) {
            return true;
        }
        ShadowingKey key = new ShadowingKey(targetElement, identifier, sourceNamespace, contextNamespace, this.namingMembership);
        return this.shadowingCache.computeIfAbsent(key,
                ignored -> this.computeHasNoShadowingConflict(targetElement, identifier, sourceNamespace, contextNamespace));
    }

    /** Checks intermediate lexical scopes for a different first binding. */
    private boolean computeHasNoShadowingConflict(Element targetElement, String identifier, Namespace sourceNamespace, Namespace contextNamespace) {
        boolean hasNoShadowingConflict = false;
        Namespace currentNamespace = sourceNamespace;
        while (currentNamespace != null) {
            Optional<Membership> visibleMembership = this.getFirstNamed(currentNamespace, true, identifier);
            if (visibleMembership.isPresent() && !this.match(targetElement, visibleMembership.get())) {
                hasNoShadowingConflict = false;
                break;
            } else if (currentNamespace == contextNamespace) {
                hasNoShadowingConflict = true;
                break;
            } else {
                currentNamespace = currentNamespace.getOwningNamespace();
            }
        }
        return hasNoShadowingConflict;
    }

    /**
     * Checks if the resolved element is either the resolved element member or if it implicitly matches the naming
     * feature of unnamed element which name computation used the resolved element.
     *
     * @param element
     *         the element to compute the name from
     * @param resolvedElement
     *         the resolution tested name in the local namespace
     * @return <code>true</code> if the elements match
     */
    private boolean match(Element element, Membership resolvedElement) {
        return this.memberElement(resolvedElement) == element || this.implicitMatch(resolvedElement, element);
    }

    private boolean implicitMatch(Membership resolvedMembership, Element context) {
        Element resolvedElement = this.memberElement(resolvedMembership);

        if (resolvedElement.getDeclaredName() == null && resolvedElement.getDeclaredShortName() == null && resolvedElement instanceof Feature feature) {
            return feature.namingFeature() == context;

        }
        return false;
    }

    /**
     * Builds a path through visible memberships, retaining alias names at every namespace segment. Only namespaces
     * that can expose the target are explored; an alias back to a visited namespace cannot contribute a valid suffix.
     */
    private String buildVisiblePath(Element element, Namespace namespace, Membership membership, Namespace sourceNamespace,
            Set<Element> pathElements, Set<Namespace> visited) {
        Element member = this.memberElement(membership);
        boolean includePrivate = this.isContainerOrIdentity(namespace, sourceNamespace);
        boolean firstSegment = visited.size() == 1;
        Optional<String> name = this.getNames(membership).stream()
                .filter(identifier -> !identifier.isBlank())
                .filter(identifier -> this.getFirstNamed(namespace, includePrivate, identifier)
                        .filter(visible -> this.match(member, visible)).isPresent())
                .filter(identifier -> !firstSegment || this.hasNoShadowingConflict(member, identifier, sourceNamespace, namespace))
                .map(identifier -> new NameHelper().toPrintableName(identifier))
                .min(Comparator.comparing(String::length));
        if (name.isEmpty()) {
            return "";
        }
        String path = "";
        if (member == element) {
            path = name.get();
        } else if (member instanceof Namespace memberNamespace && visited.add(memberNamespace)) {
            try {
                String suffix = this.getPathMemberships(memberNamespace, this.isContainerOrIdentity(memberNamespace, sourceNamespace), pathElements).stream()
                        .map(candidate -> this.buildVisiblePath(element, memberNamespace, candidate, sourceNamespace, pathElements, visited))
                        .filter(candidate -> !candidate.isBlank())
                        .min(Comparator.comparingInt(String::length))
                        .orElse("");
                if (!suffix.isBlank()) {
                    path = name.get() + "::" + suffix;
                }
            } finally {
                visited.remove(memberNamespace);
            }
        }
        return path;
    }

    /**
     * Gets the best available simple name for an element.
     *
     * @param element
     *         the element for which a name is needed
     * @return the derived name, declared name, or declared short name
     */
    private String getElementName(Element element) {
        String name = element.getName();
        if (name == null || name.isBlank()) {
            name = element.getDeclaredName();
        }
        if (name == null || name.isBlank()) {
            name = element.getDeclaredShortName();
        }
        return name;
    }

    /**
     * Gets the best available simple name for an element in printable SysML form.
     *
     * @param element
     *         the element for which a name is needed
     * @return the printable name, or an empty string
     */
    private String getPrintableElementName(Element element) {
        String name = this.getElementName(element);
        if (name == null) {
            name = "";
        }
        return new NameHelper().toPrintableName(name);
    }


    /**
     * Private access and prefix shadowing determine whether two scopes can reuse a qualified name; the alias being
     * named, which cannot be part of the name of its target, too.
     */
    private record DeresolutionKey(Element target, Namespace namespace, Namespace privateScope, Namespace shadowingScope, Membership namingMembership) {
    }

    /** Shadowing checks can be shared only for the same identifier, expected target, lexical scopes and named alias. */
    private record ShadowingKey(Element target, String identifier, Namespace sourceNamespace, Namespace contextNamespace, Membership namingMembership) {
    }

    /** A lookup result missing what the lookup in progress at depth {@code cycleCut} finds. */
    private record PartialLookup(List<Membership> memberships, int cycleCut) {
    }

    /** A name looked up in a namespace, with or without its non-public memberships and its protected inherited ones. */
    private record NameKey(Namespace namespace, boolean includeAll, boolean includeProtectedInherited, String identifier) {
    }
}
