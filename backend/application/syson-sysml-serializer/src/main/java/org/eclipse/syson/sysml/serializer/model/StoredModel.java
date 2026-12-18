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
package org.eclipse.syson.sysml.serializer.model;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.common.notify.Adapter;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.syson.sysml.serializer.names.NameEscaper;
import org.eclipse.syson.sysml.serializer.tokens.SysMLTokens;
import org.omg.sysml.adapter.ElementAdapter;
import org.omg.sysml.lang.sysml.ActionUsage;
import org.omg.sysml.lang.sysml.ConjugatedPortDefinition;
import org.omg.sysml.lang.sysml.Element;
import org.omg.sysml.lang.sysml.Feature;
import org.omg.sysml.lang.sysml.FeatureChaining;
import org.omg.sysml.lang.sysml.Membership;
import org.omg.sysml.lang.sysml.Namespace;
import org.omg.sysml.lang.sysml.OwningMembership;
import org.omg.sysml.lang.sysml.PerformActionUsage;
import org.omg.sysml.lang.sysml.PortDefinition;
import org.omg.sysml.lang.sysml.Redefinition;
import org.omg.sysml.lang.sysml.ReferenceSubsetting;
import org.omg.sysml.lang.sysml.Relationship;
import org.omg.sysml.lang.sysml.SysMLPackage;
import org.omg.sysml.lang.sysml.Type;
import org.omg.sysml.lang.sysml.Usage;
import org.omg.sysml.lang.sysml.VariantMembership;

/**
 * Reads a SysML model from its stored features and its containment only, so that serialization never changes it.
 * <p>
 * The derived features of the metamodel (names, qualified names, relationship targets, owning namespaces, element ids,
 * name resolution) are computed by the SysML logic. That computation resolves proxies, which replaces them in place,
 * notifies and can load resources, and it attaches the logic's own adapters and caches to the elements it visits.
 * Every model read of the serializer that would need a derived feature goes through this class instead. Its answers
 * follow the SysML definitions restricted to what the model states explicitly: a name implied by a relationship that
 * the logic would compute, such as an implicit redefinition, is not seen, and a proxy is never looked through.
 * </p>
 *
 * @author <a href="mailto:cedric.brun@obeo.fr">Cedric Brun</a>
 */
public final class StoredModel {

    private static final EReference RELATIONSHIP_TARGET = SysMLPackage.eINSTANCE.getRelationship_Target();

    /** Stored identifier metadata is resolved once without assigning any model identifiers. */
    private static final Field ELEMENT_ID_FIELD = new ElementIdFieldLookup().read();

    private final NameEscaper nameEscaperHelper = new NameEscaper();


    private final SafeEmfAccess safeEmfAccessHelper = new SafeEmfAccess();

    /** The private field of {@link ElementAdapter} that holds an assigned element id, or {@code null}. */

    /**
     * Creates queries for stored model values.
     */
    public StoredModel() {
        // Stateless helper.
    }

    /**
     * Returns the first stored value of a reference, which may be a proxy, without resolving it.
     *
     * @param object
     *            the object holding the reference
     * @param reference
     *            the reference to read
     * @return the first referenced element, or {@code null}
     */
    public Element value(final EObject object, final EReference reference) {
        return this.values(object, reference).stream().findFirst().orElse(null);
    }

    /**
     * Returns the stored values of a reference, proxies included, without resolving them.
     *
     * @param object
     *            the object holding the reference
     * @param reference
     *            the reference to read
     * @return the referenced elements in list order
     */
    public List<Element> values(final EObject object, final EReference reference) {
        return this.safeEmfAccessHelper.unresolvedValues(object, reference).stream()
                .filter(Element.class::isInstance)
                .map(Element.class::cast)
                .toList();
    }

    /**
     * Returns the targets of a relationship: its owned member for an owning membership, otherwise the values of the
     * stored references that redefine or subset {@code Relationship::target}, such as the type of a feature typing or
     * the imported namespace of an import. Proxies are returned unresolved.
     *
     * @param relationship
     *            the relationship, or {@code null}
     * @return the targets, without duplicates
     */
    public List<Element> targets(final Relationship relationship) {
        List<Element> targets = List.of();
        if (relationship instanceof OwningMembership) {
            targets = relationship.getOwnedRelatedElement().stream().limit(1).toList();
        } else if (relationship != null) {
            targets = this.values(relationship, RELATIONSHIP_TARGET);
        }
        return targets;
    }

    /**
     * Returns the member of a membership: the owned member of an owning membership, otherwise the stored member, which
     * may be a proxy.
     *
     * @param membership
     *            the membership, or {@code null}
     * @return the member, or {@code null}
     */
    public Element memberElement(final Membership membership) {
        Element member = null;
        if (membership instanceof OwningMembership) {
            member = membership.getOwnedRelatedElement().stream().findFirst().orElse(null);
        } else if (membership != null) {
            member = this.value(membership, SysMLPackage.eINSTANCE.getMembership_MemberElement());
        }
        return member;
    }

    /**
     * Returns the name under which a membership makes its member visible: the name of an owned member, or the alias
     * name of another membership.
     *
     * @param membership
     *            the membership, or {@code null}
     * @return the member name, or {@code null}
     */
    public String memberName(final Membership membership) {
        String name = null;
        if (membership instanceof OwningMembership) {
            name = this.name(this.memberElement(membership));
        } else if (membership != null) {
            name = membership.getMemberName();
        }
        return name;
    }

    /**
     * Returns the short name under which a membership makes its member visible.
     *
     * @param membership
     *            the membership, or {@code null}
     * @return the member short name, or {@code null}
     */
    public String memberShortName(final Membership membership) {
        String shortName = null;
        if (membership instanceof OwningMembership) {
            shortName = this.shortName(this.memberElement(membership));
        } else if (membership != null) {
            shortName = membership.getMemberShortName();
        }
        return shortName;
    }

    /**
     * Returns the owner of an element: the element owning its owning relationship, or, for a relationship, the element
     * owning it.
     *
     * @param element
     *            the element, or {@code null}
     * @return the owner, or {@code null} for a root or a {@code null} element
     */
    public Element owner(final Element element) {
        if (element == null) {
            return null;
        }
        EObject container = element.eContainer();
        if (!(element instanceof Relationship) && container instanceof final Relationship owningRelationship) {
            container = owningRelationship.eContainer();
        }
        Element owner = null;
        if (container instanceof final Element containerElement) {
            owner = containerElement;
        }
        return owner;
    }

    /**
     * Returns the port definition that a resolved conjugated port definition conjugates: its owner, since the
     * conjugated definition is owned by the original one and has no name of its own.
     *
     * @param element
     *            the element, or {@code null}
     * @return the original port definition, or {@code null} for any other element
     */
    public Element originalPortDefinition(final Element element) {
        Element original = null;
        if (element instanceof ConjugatedPortDefinition && !element.eIsProxy() && this.owner(element) instanceof final PortDefinition owner) {
            original = owner;
        }
        return original;
    }

    /**
     * Returns the namespace in which an element is a member through its owning membership.
     *
     * @param element
     *            the element, or {@code null}
     * @return the owning namespace, or {@code null} when the element is {@code null} or not owned through a membership
     */
    public Namespace owningNamespace(final Element element) {
        Namespace namespace = null;
        if (element != null && element.eContainer() instanceof final OwningMembership membership && membership.eContainer() instanceof final Namespace owner) {
            namespace = owner;
        }
        return namespace;
    }

    /**
     * Returns the type that owns a feature through its owning relationship.
     *
     * @param feature
     *            the feature, or {@code null}
     * @return the owning type, or {@code null}
     */
    public Type owningType(final Feature feature) {
        Type type = null;
        if (feature != null && feature.eContainer() instanceof final Relationship relationship && relationship.eContainer() instanceof final Type owner) {
            type = owner;
        }
        return type;
    }

    /**
     * Returns the effective name of an element: its declared name, or, for a feature without declared name or short
     * name, the effective name of its naming feature.
     *
     * @param element
     *            the element, or {@code null}
     * @return the name, or {@code null}
     */
    public String name(final Element element) {
        return this.effectiveName(element, true, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    /**
     * Returns the effective short name of an element, following the same naming feature as {@link #name(Element)}.
     *
     * @param element
     *            the element, or {@code null}
     * @return the short name, or {@code null}
     */
    public String shortName(final Element element) {
        return this.effectiveName(element, false, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    /**
     * Returns the name of an element as it is written in a qualified name: its escaped name, else its escaped short
     * name.
     *
     * @param element
     *            the element
     * @return the escaped name, or {@code null} when the element has neither
     */
    public String escapedName(final Element element) {
        String escapedName = null;
        String name = this.name(element);
        if (name == null) {
            name = this.shortName(element);
        }
        if (name != null) {
            escapedName = this.nameEscaperHelper.escapeDeclaredName(name);
        }
        return escapedName;
    }

    /**
     * Returns the qualified name of an element from its owning namespaces: {@code null} when the element or one of its
     * owning namespaces is unnamed, or when it is not owned through memberships up to a root namespace.
     *
     * @param element
     *            the element
     * @return the qualified name, or {@code null}
     */
    public String qualifiedName(final Element element) {
        final Namespace owningNamespace = this.owningNamespace(element);
        final String escapedName = this.escapedName(element);
        if (owningNamespace == null || escapedName == null) {
            return null;
        }
        final String qualification = this.qualification(owningNamespace);
        String qualifiedName = null;
        if (qualification != null && qualification.isEmpty()) {
            qualifiedName = escapedName;
        } else if (qualification != null) {
            qualifiedName = qualification + SysMLTokens.NAMESPACE_SEPARATOR + escapedName;
        }
        return qualifiedName;
    }

    /** Returns the qualified name of a namespace as a qualification: empty for a root namespace, which has no name. */
    private String qualification(final Namespace namespace) {
        String qualification = "";
        if (this.owner(namespace) != null) {
            qualification = this.qualifiedName(namespace);
        }
        return qualification;
    }



    /**
     * Computes an effective name with a guard against naming cycles. The naming feature of a variant usage is its
     * referenced feature; that of another feature is the feature its first owned redefinition redefines. A proxy has
     * no name.
     */
    private String effectiveName(final Element element, final boolean declaredName, final Set<Element> visited) {
        if (element == null || element.eIsProxy() || !visited.add(element)) {
            return null;
        }
        String name = element.getDeclaredShortName();
        if (declaredName) {
            name = element.getDeclaredName();
        }
        if (element instanceof final Feature feature && element.getDeclaredName() == null && element.getDeclaredShortName() == null) {
            name = this.effectiveName(this.namingFeature(feature), declaredName, visited);
        }
        return name;
    }

    /**
     * Returns the feature an unnamed feature is named after, from its explicit relationships only: the redefined
     * feature of its first owned redefinition, or, for a variant usage, the referenced feature of its owned reference
     * subsetting. A perform action usage, such as {@code perform massTests;}, is named after the action it performs,
     * the referenced feature of its owned reference subsetting or the last feature of that chain, else as any other
     * feature. As in the SysML logic, a relationship is owned by the feature only when the feature is its specific end
     * (the redefining or referencing feature).
     *
     * @param feature
     *            the feature
     * @return the naming feature, possibly a proxy, or {@code null}
     */
    public Feature namingFeature(final Feature feature) {
        Feature naming = null;
        if (feature instanceof final PerformActionUsage performAction) {
            naming = this.performedAction(performAction);
        }
        if (naming == null) {
            naming = this.firstNamingTarget(feature, feature instanceof Usage && feature.eContainer() instanceof VariantMembership);
        }
        return naming;
    }

    /** Returns the action a perform action usage performs, as the SysML logic derives it, or {@code null}. */
    private Feature performedAction(final PerformActionUsage performAction) {
        Element performed = this.firstNamingTarget(performAction, true);
        if (performed instanceof final Feature referenced) {
            final List<Element> chain = referenced.getOwnedRelationship().stream()
                    .filter(FeatureChaining.class::isInstance)
                    .map(chaining -> this.value(chaining, SysMLPackage.eINSTANCE.getFeatureChaining_ChainingFeature()))
                    .toList();
            if (!chain.isEmpty()) {
                performed = chain.get(chain.size() - 1);
            }
        }
        Feature action = null;
        if (performed instanceof final ActionUsage actionUsage) {
            action = actionUsage;
        }
        return action;
    }

    private Feature firstNamingTarget(final Feature feature, final boolean referencing) {
        return feature.getOwnedRelationship().stream()
                .filter(relationship -> !relationship.isImplied())
                .map(relationship -> this.namingTarget(feature, relationship, referencing))
                .filter(target -> target != null)
                .findFirst()
                .orElse(null);
    }

    /**
     * Returns the feature that one owned relationship names the feature after: the referenced feature of its reference
     * subsetting when the feature is named after the feature it references, else the redefined feature of its
     * redefinition, when the feature is the specific end of the relationship.
     */
    private Feature namingTarget(final Feature feature, final Relationship relationship, final boolean referencing) {
        final SysMLPackage sysml = SysMLPackage.eINSTANCE;
        Feature target = null;
        if (referencing && relationship instanceof ReferenceSubsetting
                && this.isReferencingEnd(feature, relationship)) {
            target = this.featureValue(relationship, sysml.getReferenceSubsetting_ReferencedFeature());
        } else if (!referencing && relationship instanceof Redefinition
                && this.value(relationship, sysml.getRedefinition_RedefiningFeature()) == feature) {
            target = this.featureValue(relationship, sysml.getRedefinition_RedefinedFeature());
        }
        return target;
    }

    /**
     * Tells whether a feature is the referencing end of a reference subsetting it owns: the stored end, else, when the
     * end is not stored, the owning feature, as SysON derives it. A model projected from SysON never stores that end,
     * which a parsed model does.
     */
    private boolean isReferencingEnd(final Feature feature, final Relationship relationship) {
        final Element storedEnd = this.value(relationship, SysMLPackage.eINSTANCE.getReferenceSubsetting_ReferencingFeature());
        return storedEnd == feature || storedEnd == null && relationship.getOwningRelatedElement() == feature;
    }

    private Feature featureValue(final Relationship relationship, final EReference reference) {
        Feature feature = null;
        if (this.value(relationship, reference) instanceof final Feature target) {
            feature = target;
        }
        return feature;
    }

    /**
     * Returns the element id already assigned to an element, without creating one. The id is held by the SysML logic
     * adapter of the element, which assigns a new id when it is first read; an element without that adapter or without
     * an assigned id therefore has no id here.
     *
     * @param element
     *            the element
     * @return the assigned element id, or {@code null}
     */
    @SuppressWarnings("checkstyle:IllegalCatch")
    public String existingElementId(final Element element) {
        String elementId = null;
        if (ELEMENT_ID_FIELD != null) {
            for (final Adapter adapter : element.eAdapters()) {
                if (adapter instanceof final ElementAdapter elementAdapter) {
                    try {
                        elementId = (String) ELEMENT_ID_FIELD.get(elementAdapter);
                    } catch (final IllegalAccessException | RuntimeException exception) {
                        // The logic changed its internals; reading the id would assign one, so there is none.
                        elementId = null;
                    }
                }
            }
        }
        return elementId;
    }

    /**
     * Tells whether the context a usage is read back in is part of the serialized model: a usage without owner, such as
     * the root of a parser fragment, or a variant of a variation without owner, may be inserted anywhere, and its
     * featuring type is then unknown rather than absent.
     *
     * @param usage
     *         the usage to write
     * @return {@code true} if the usage and, for a variant, its variation have an owner
     */
    public boolean hasKnownReadBackContext(final Usage usage) {
        boolean known = false;
        if (usage.eContainer() instanceof final Membership membership && membership.eContainer() != null) {
            known = true;
            if (membership instanceof VariantMembership && membership.eContainer() instanceof final Usage variation && variation.isVariation()) {
                known = this.hasKnownReadBackContext(variation);
            }
        }
        return known;
    }

    /** Resolves optional reflective metadata without depending on a model instance. */
    private static final class ElementIdFieldLookup {

        /** Creates the metadata lookup used during class initialization. */
        private ElementIdFieldLookup() {
            // Single initialization helper.
        }

        /**
         * Reads the stored element identifier field when reflective access is available.
         *
         * @return the accessible field, or null when the runtime denies access
         */
        @SuppressWarnings("checkstyle:IllegalCatch")
        private Field read() {
            try {
                final Field field = ElementAdapter.class.getDeclaredField("elementId");
                field.setAccessible(true);
                return field;
            } catch (final NoSuchFieldException | RuntimeException exception) {
                // Without access to the stored id, no element id can be read without assigning one.
                return null;
            }
        }
    }

}
