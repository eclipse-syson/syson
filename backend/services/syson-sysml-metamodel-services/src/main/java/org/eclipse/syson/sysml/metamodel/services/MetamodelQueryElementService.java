/*******************************************************************************
 * Copyright (c) 2025, 2026 Obeo.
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
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.EList;
import org.eclipse.syson.sysml.ActorMembership;
import org.eclipse.syson.sysml.AllocationUsage;
import org.eclipse.syson.sysml.BooleanExpression;
import org.eclipse.syson.sysml.CaseDefinition;
import org.eclipse.syson.sysml.CaseUsage;
import org.eclipse.syson.sysml.ConcernUsage;
import org.eclipse.syson.sysml.ConnectionUsage;
import org.eclipse.syson.sysml.Comment;
import org.eclipse.syson.sysml.Connector;
import org.eclipse.syson.sysml.ConstraintUsage;
import org.eclipse.syson.sysml.Documentation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.EndFeatureMembership;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureChainExpression;
import org.eclipse.syson.sysml.FeatureChaining;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.FlowUsage;
import org.eclipse.syson.sysml.FramedConcernMembership;
import org.eclipse.syson.sysml.InterfaceDefinition;
import org.eclipse.syson.sysml.MetadataUsage;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.PortUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReferenceSubsetting;
import org.eclipse.syson.sysml.ReferenceUsage;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.RequirementConstraintMembership;
import org.eclipse.syson.sysml.RequirementDefinition;
import org.eclipse.syson.sysml.RequirementUsage;
import org.eclipse.syson.sysml.ResultExpressionMembership;
import org.eclipse.syson.sysml.StakeholderMembership;
import org.eclipse.syson.sysml.StateUsage;
import org.eclipse.syson.sysml.SubjectMembership;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.TransitionUsage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.metamodel.services.textual.SysONTextSerializer;

/**
 * Element-related services doing queries. This class should not depend on sirius-web services or other spring services.
 *
 * @author arichard
 */
public class MetamodelQueryElementService {

    /**
     * Qualified name of the metadata used to annotate a requirement derivation connection ({@code #derivation}).
     */
    private static final String DERIVATION_METADATA = "RequirementDerivation::DerivationMetadata";

    /**
     * Qualified name of the metadata used to annotate the original requirement end ({@code #original}).
     */
    private static final String ORIGINAL_REQUIREMENT_METADATA = "RequirementDerivation::OriginalRequirementMetadata";

    /**
     * Qualified name of the metadata used to annotate a derived requirement end ({@code #derive}).
     */
    private static final String DERIVED_REQUIREMENT_METADATA = "RequirementDerivation::DerivedRequirementMetadata";

    /**
     * Qualified name of the standard library {@code ConnectionDefinition} used to type a requirement derivation.
     */
    private static final String DERIVATION_CONNECTION_DEFINITION = "DerivationConnections::Derivation";

    /**
     * Collects at most {@code maxResults} chains selected by {@link #streamFeatureChains(Type, BiPredicate, BiPredicate)},
     * stopping traversal as soon as the limit is reached. This bounds the result size, not the number of visited candidates
     * or the computation time when predicates reject candidates.
     *
     * @param context
     *            the non-null accessing context, excluded from the returned chains
     * @param shouldTraverseFeature
     *            receives the accessing type and candidate feature; returning false excludes the candidate and its branch before
     *            terminal selection. A null predicate accepts every candidate. See
     *            {@link #streamFeatureChains(Type, BiPredicate, BiPredicate)} for the contract and an example.
     * @param shouldIncludeFeatureChain
     *            receives the root context and a complete, unmodifiable chain; true retains that chain without pruning
     *            descendants. Null retains every chain. See
     *            {@link #streamFeatureChains(Type, BiPredicate, BiPredicate)} for the contract and an example.
     * @param maxResults
     *            the non-negative maximum number of selected chains; zero returns an empty list without traversing the model
     * @return an unmodifiable list of unmodifiable feature chains, in traversal order, possibly truncated
     * @throws NullPointerException
     *            if the context is null
     * @throws IllegalArgumentException
     *            if maxResults is negative
     */
    public List<List<Feature>> getAllFeatureChains(Type context, BiPredicate<Type, Feature> shouldTraverseFeature, BiPredicate<Type, List<Feature>> shouldIncludeFeatureChain,
            int maxResults) {
        return this.streamFeatureChains(context, shouldTraverseFeature, shouldIncludeFeatureChain).limit(maxResults).toList();
    }

    /**
     * Streams feature chains lazily in depth-first membership order, visiting each feature before its descendants.
     * Chains exclude the root context and retain feature identities. Traversal follows owned and inherited feature
     * memberships, including untyped usages. Effective redefinitions are applied before the predicates; excluding a
     * replacement never restores its sources.
     * <p>
     * Cycles are tracked per branch by context and feature-type identity. The first repetition allows child discovery;
     * subsequent repetitions stop inherited expansion but retain effective owned features of newly encountered contexts.
     * An already active context is not expanded again at that boundary. New types remain traversable after a cycle,
     * and sibling branches are independent.
     * </p>
     * <p>
     * Traversal receives the current accessing type and candidate feature. Chain selection receives the root context
     * and a complete, unmodifiable snapshot, including the candidate. For example:
     * </p>
     * <pre>{@code
     * part def Child { attribute x; }
     * part def Context {
     *     part left : Child;
     *     part right : Child;
     * }
     * }</pre>
     * With {@code context} referring to {@code Context} and {@code right} to its second part:
     * <pre>{@code
     * streamFeatureChains(context,
     *         (accessingType, feature) -> feature != right,
     *         (root, chain) -> chain.getLast() instanceof AttributeUsage);
     * }</pre>
     * This emits only {@code [left, x]}: right's branch is pruned, while left is traversed without being selected.
     * Traversal receives {@code Context} for left and right, and {@code left} for x, rather than {@code Child}.
     * Selection always receives {@code Context}, with {@code [left]} then {@code [left, x]}. The accepted snapshot is
     * also the emitted result and remains unchanged when traversal continues.
     * <p>
     * Consume the stream within the model's read-access lifetime, without model changes. Predicates run on consumption,
     * must be deterministic and must not mutate the model. Invocation counts are unspecified and results are not cached.
     * </p>
     *
     * @param context
     *            the non-null accessing context, checked immediately and excluded from the returned chains
     * @param shouldTraverseFeature
     *            evaluated first with the accessing type and candidate; false excludes the candidate and its entire
     *            branch without evaluating the chain predicate. Null accepts every candidate.
     * @param shouldIncludeFeatureChain
     *            receives the root context and the complete, non-empty, unmodifiable chain; true emits that chain.
     *            False skips only the result and still explores descendants. Null includes every chain.
     * @return a sequential, lazy stream of unmodifiable feature chains
     * @throws NullPointerException
     *            if the context is null
     */
    public Stream<List<Feature>> streamFeatureChains(Type context, BiPredicate<Type, Feature> shouldTraverseFeature, BiPredicate<Type, List<Feature>> shouldIncludeFeatureChain) {
        return new AccessibleFeatureChainsComputer(context, shouldTraverseFeature, shouldIncludeFeatureChain).compute();
    }

    /**
     * Return {@code true} if the provided {@code element} is an actor, {@code false} otherwise.
     * <p>
     * An actor (typically of a UseCase or Requirement) is a kind of parameter stored in an {@link ActorMembership}.
     * </p>
     *
     * @param element
     *            the element to check
     * @return {@code true} if the provided {@code element} is an actor, {@code false} otherwise
     */
    public boolean isActor(Element element) {
        return element instanceof PartUsage && element.getOwningMembership() instanceof ActorMembership;
    }

    /**
     * Return {@code true} if the provided {@code element} is a subject, {@code false} otherwise.
     * <p>
     * A subject (typically of a UseCase or Requirement) is a kind of parameter stored in an {@link SubjectMembership}.
     * </p>
     *
     * @param element
     *            the element to check
     * @return {@code true} if the provided {@code element} is a subject, {@code false} otherwise
     */
    public boolean isSubject(Element element) {
        return element instanceof ReferenceUsage && element.getOwningMembership() instanceof SubjectMembership;
    }

    /**
     * Return {@code true} if the provided {@code element} is a stakeholder, {@code false} otherwise.
     * <p>
     * A stakeholder is a kind of parameter stored in an {@link StakeholderMembership}.
     * </p>
     *
     * @param element
     *            the element to check
     * @return {@code true} if the provided {@code element} is an stakeholder, {@code false} otherwise
     */
    public boolean isStakeholder(Element element) {
        return element instanceof PartUsage && element.getOwningMembership() instanceof StakeholderMembership;
    }

    /**
     * Gets the body of the first documentation owned by an element.
     *
     * @param element
     *            the documented element
     * @return the documentation body, or an empty string
     */
    public String getDocumentation(Element element) {
        if (element.getDocumentation().isEmpty()) {
            return "";
        }
        return element.getDocumentation().get(0).getBody();
    }

    /**
     * Gets the first non-documentation comment associated with an element.
     *
     * @param element
     *            the commented element
     * @return the comment, or {@code null}
     */
    public Comment getComment(Element element) {
        if (!element.getOwnedAnnotation().isEmpty()) {
            return element.getOwnedAnnotation().stream()
                    .map(annotation -> annotation.getAnnotatingElement())
                    .filter(Comment.class::isInstance)
                    .map(Comment.class::cast)
                    .filter(comment -> !(comment instanceof Documentation))
                    .findFirst()
                    .orElse(null);
        }
        return element.getOwnedElement().stream()
                .filter(Comment.class::isInstance)
                .map(Comment.class::cast)
                .filter(comment -> !(comment instanceof Documentation))
                .findFirst()
                .orElse(null);
    }

    /**
     * Gets the body of the first non-documentation comment associated with an element.
     *
     * @param element
     *            the commented element
     * @return the comment body, or an empty string
     */
    public String getCommentBody(Element element) {
        Comment comment = this.getComment(element);
        if (comment == null) {
            return "";
        }
        return comment.getBody();
    }

    /**
     * Check if a given {@link Element element} is an {@link Expression expression} definition. We can not simply rely
     * on whether the element is an instance of {@link Expression expression} as many types in SysMLv2 inherit from this
     * type without being themselves an actual expressions.
     *
     * @param element
     *            the element to test.
     * @return true if the element is an actual expression definition.
     */
    public boolean isExpressionDefinition(Element element) {
        return element instanceof Expression && !(element instanceof Usage) && !(element instanceof BooleanExpression);
    }

    /**
     * Check is a given {@link Element element} is a top-level {@link Expression expression}. In most cases, end-users
     * are only interested with these and not the internal elements which are technically also expressions but represent
     * parts of the overall expression.
     *
     * @param element
     *            the element to test.
     * @return true if the element is a top-level expression definition.
     */
    public boolean isTopLevelExpression(Element element) {
        boolean result = false;
        if (this.isExpressionDefinition(element)) {
            result = true;
            var ancestor = element.getOwner();
            while (ancestor != null) {
                if (this.isExpressionDefinition(ancestor)) {
                    result = false;
                    break;
                }
                ancestor = ancestor.getOwner();
            }
        }
        return result;
    }

    /**
     * Check if a given {@code element} has a single/non-ambiguous existing {@link Expression} definition associated,
     * either directly or through an owned {@link FeatureValue}.
     *
     * @param element
     *            the element to test
     * @return true if the element has a single existing associated expression definition.
     */
    public boolean hasSingleExpressionDefinition(Element element) {
        return this.findSingleExpressionDefinition(element).isPresent();
    }

    /**
     * Check whether a given {@link Element element} can contain an {@link Expression}.
     *
     * @param element
     *            the element to test.
     * @return true if the element can contain an expression.
     */
    public boolean canContainExpressionDefinition(Element element) {
        return !this.getCompatibleExpressionOwnerships(element).isEmpty();
    }

    /**
     * Given an {@link Element element}, returns the list of all {@link OwningMembership owning memberships} through
     * which it can contain an {@link Expression expression}.
     *
     * @param element
     *            a SysML {@link Element element}.
     * @return the owning memberships through which the element may contain an expression.
     */
    public List<OwningMembership> getCompatibleExpressionOwnerships(Element element) {
        var result = new ArrayList<OwningMembership>();

        // KerML 8.3.4.10.2 FeatureValue: "A FeatureValue is a Membership that identifies a particular member
        // Expression that provides the value of the Feature that owns the FeatureValue."
        if (element instanceof Feature) {
            result.add(SysmlFactory.eINSTANCE.createFeatureValue());
        }

        return result;
    }

    /**
     * Finds a single/non-ambiguous existing {@link Expression} definition associated with a given {@code element},
     * either directly or through an owned {@link FeatureValue}.
     *
     * @param element
     *            the element to test
     * @return the single associated expression definition, or an empty optional if none or more than one exists.
     */
    public Optional<Expression> findSingleExpressionDefinition(Element element) {
        Optional<Expression> result = Optional.empty();
        if (this.isExpressionDefinition(element)) {
            result = Optional.of((Expression) element);
        } else {
            EList<Element> ownedElements;
            if (element instanceof Relationship relationship) {
                ownedElements = relationship.getOwnedRelatedElement();
            } else {
                ownedElements = element.getOwnedElement();
            }
            var expressionCandidates = new LinkedHashSet<Expression>();
            ownedElements.stream()
                    .filter(this::isExpressionDefinition)
                    .map(Expression.class::cast)
                    .forEach(expressionCandidates::add);
            if (element instanceof Feature feature) {
                feature.getOwnedRelationship().stream()
                        .filter(FeatureValue.class::isInstance)
                        .map(FeatureValue.class::cast)
                        .map(FeatureValue::getValue)
                        .filter(Objects::nonNull)
                        .filter(this::isExpressionDefinition)
                        .forEach(expressionCandidates::add);
            }
            if (expressionCandidates.size() == 1) {
                result = Optional.of(expressionCandidates.getFirst());
            }
        }
        return result;
    }

    /**
     * Returns editable SysML for the expression in its original referencing scope.
     *
     * @param expression
     *            an expression.
     * @return the expression fragment, or an empty string for a missing expression.
     */
    public String getExpressionTextualRepresentation(Expression expression) {
        return new SysONTextSerializer().serialize(expression);
    }

    /**
     * Get the source of a {@link Connector}.
     *
     * @param connector
     *            a {@link Connector}
     * @return the source feature
     */
    public Feature getConnectorSource(Connector connector) {
        Feature sourceFeature = connector.getSourceFeature();
        if (sourceFeature != null) {
            return sourceFeature.getFeatureTarget();
        }
        return null;
    }

    /**
     * Get the targets of a {@link Connector}.
     *
     * @param connector
     *            a {@link Connector}
     * @return a list of targets
     */
    public List<Feature> getConnectorTarget(Connector connector) {
        return connector.getTargetFeature().stream()
                .filter(Objects::nonNull)
                .map(Feature::getFeatureTarget)
                .toList();
    }

    /**
     * Return {@code true} if the provided {@link ConnectionUsage} is a requirement derivation, {@code false} otherwise.
     * <p>
     * SysML v2 has no dedicated metaclass for requirement derivation: a derivation is a {@link ConnectionUsage} either
     * annotated with the {@code #derivation} metadata or typed by the {@code DerivationConnections::Derivation}
     * connection definition (see SysML v2 specification, {@code RequirementDerivation} and
     * {@code DerivationConnections} standard libraries).
     * </p>
     *
     * @param connectionUsage
     *            the {@link ConnectionUsage} to check
     * @return {@code true} if the provided {@link ConnectionUsage} is a requirement derivation, {@code false} otherwise
     */
    public boolean isRequirementDerivation(ConnectionUsage connectionUsage) {
        if (connectionUsage == null) {
            return false;
        }
        // The metadata is checked first: it does not need the types of the connection to be resolved.
        return this.hasAppliedMetadata(connectionUsage, DERIVATION_METADATA)
                || connectionUsage.getConnectionDefinition().stream()
                        .filter(Objects::nonNull)
                        .anyMatch(definition -> DERIVATION_CONNECTION_DEFINITION.equals(definition.getQualifiedName()));
    }

    /**
     * Get the original requirement of the given requirement derivation, i.e. the requirement the other ends are derived
     * from.
     * <p>
     * The original end is the one annotated with the {@code #original} metadata. When no end carries that metadata (for
     * example when the derivation is only typed by {@code DerivationConnections::Derivation}), the first related
     * feature is used, as the standard library declares {@code originalRequirement} as the first end of a
     * {@code Derivation}.
     * </p>
     *
     * @param connectionUsage
     *            a requirement derivation
     * @return the original requirement, or {@code null} if it cannot be computed
     */
    public Feature getDerivationOriginalEnd(ConnectionUsage connectionUsage) {
        return this.getAnnotatedDerivationEnd(connectionUsage, ORIGINAL_REQUIREMENT_METADATA)
                .orElseGet(() -> this.getDerivationEndAt(connectionUsage, 0));
    }

    /**
     * Get the derived requirement of the given binary requirement derivation.
     * <p>
     * The derived end is the one annotated with the {@code #derive} metadata. When no end carries that metadata, the
     * second related feature is used, as the standard library declares the {@code derivedRequirements} ends after the
     * {@code originalRequirement} one. Only binary derivations are handled: for an n-ary derivation the first derived
     * end is returned.
     * </p>
     *
     * @param connectionUsage
     *            a requirement derivation
     * @return the derived requirement, or {@code null} if it cannot be computed
     */
    public Feature getDerivationDerivedEnd(ConnectionUsage connectionUsage) {
        return this.getAnnotatedDerivationEnd(connectionUsage, DERIVED_REQUIREMENT_METADATA)
                .orElseGet(() -> this.getDerivationEndAt(connectionUsage, 1));
    }

    /**
     * Get the feature referenced by the connector end annotated with the given metadata.
     *
     * @param connectionUsage
     *            a requirement derivation
     * @param metadataQualifiedName
     *            the qualified name of the metadata identifying the searched end
     * @return an optional feature referenced by the matching end
     */
    private Optional<Feature> getAnnotatedDerivationEnd(ConnectionUsage connectionUsage, String metadataQualifiedName) {
        if (connectionUsage == null) {
            return Optional.empty();
        }
        return connectionUsage.getConnectorEnd().stream()
                .filter(end -> this.hasAppliedMetadata(end, metadataQualifiedName))
                .map(this::resolveEnd)
                .filter(Objects::nonNull)
                .findFirst();
    }

    /**
     * Resolve the element referenced by a connection end.
     *
     * @param end
     *            an end feature
     * @return the referenced feature, or {@code null} if the end references nothing
     */
    private Feature resolveEnd(Feature end) {
        ReferenceSubsetting referenceSubsetting = end.getOwnedReferenceSubsetting();
        if (referenceSubsetting == null || referenceSubsetting.getSubsettedFeature() == null) {
            return null;
        }
        return referenceSubsetting.getSubsettedFeature().getFeatureTarget();
    }

    /**
     * Get the related feature of the given connector at the given index.
     *
     * @param connectionUsage
     *            a {@link ConnectionUsage}
     * @param index
     *            the index of the searched related feature
     * @return the related feature at the given index, or {@code null} if there is no such feature
     */
    private Feature getDerivationEndAt(ConnectionUsage connectionUsage, int index) {
        Feature end = null;
        if (connectionUsage != null) {
            EList<Feature> ends = connectionUsage.getConnectorEnd();
            if (ends.size() > index) {
                end = ends.get(index);
            }
        }
        if (end == null) {
            return null;
        }
        return this.resolveEnd(end);
    }

    /**
     * Return {@code true} if the given element has the metadata with the given qualified name applied on it.
     * <p>
     * Prefix metadata (e.g. {@code #derivation}) are stored as {@link MetadataUsage} owned by the annotated element.
     * </p>
     *
     * @param element
     *            the element to check
     * @param metadataQualifiedName
     *            the qualified name of the searched metadata definition
     * @return {@code true} if the metadata is applied on the given element, {@code false} otherwise
     */
    private boolean hasAppliedMetadata(Element element, String metadataQualifiedName) {
        if (element == null) {
            return false;
        }
        return element.getOwnedRelationship().stream()
                .filter(OwningMembership.class::isInstance)
                .map(OwningMembership.class::cast)
                .flatMap(owningMembership -> owningMembership.getOwnedRelatedElement().stream())
                .filter(MetadataUsage.class::isInstance)
                .map(MetadataUsage.class::cast)
                .map(MetadataUsage::getMetadataDefinition)
                .filter(Objects::nonNull)
                .anyMatch(metadataDefinition -> metadataQualifiedName.equals(metadataDefinition.getQualifiedName()));
    }

    /**
     * Get the source element of an allocate edge.
     *
     * @param allocationUsage
     *            an {@link AllocationUsage}
     * @return the source element or {@code null}
     */
    public Element getSourceAllocateEdge(AllocationUsage allocationUsage) {
        var features = this.getConnectorEdgeFeatures(allocationUsage);
        if (features.size() == 2) {
            return this.getFeatureElement(features.getFirst());
        }
        return null;
    }

    /**
     * Get the target element of an allocate edge.
     *
     * @param allocationUsage
     *            an {@link AllocationUsage}
     * @return the target element or {@code null}
     */
    public Element getTargetAllocateEdge(AllocationUsage allocationUsage) {
        var features = this.getConnectorEdgeFeatures(allocationUsage);
        if (features.size() == 2) {
            return this.getFeatureElement(features.get(1));
        }
        return null;
    }

    /**
     * Get the source element of a flow usage edge.
     *
     * @param flowUsage
     *            a {@link FlowUsage}
     * @return the source element or {@code null}
     */
    public Element getSourceFlowUsageEdge(FlowUsage flowUsage) {
        var features = this.getConnectorEdgeFeatures(flowUsage);
        if (features.size() == 2) {
            return this.getFeatureElement(features.getFirst());
        }
        return null;
    }

    /**
     * Get the target element of a flow usage edge.
     *
     * @param flowUsage
     *            a {@link FlowUsage}
     * @return the target element or {@code null}
     */
    public Element getTargetFlowUsageEdge(FlowUsage flowUsage) {
        var features = this.getConnectorEdgeFeatures(flowUsage);
        if (features.size() == 2) {
            return this.getFeatureElement(features.getLast());
        }
        return null;
    }

    /**
     * Get the closest common owner for both given {@link Element}.
     *
     * @param e1
     *            an Element
     * @param e2
     *            another Element
     * @return an optional common owning ancestor with the expected type
     */
    public <T extends Element> Optional<T> getCommonOwnerAncestor(Element e1, Element e2, Class<T> expectedType, Predicate<T> test) {

        // Collect all owners of e1;
        List<T> e1Owners = new ArrayList<>();
        Element currentE1Owner = e1;
        while (currentE1Owner != null) {
            if (expectedType.isInstance(currentE1Owner) && (test == null || test.test(expectedType.cast(currentE1Owner)))) {
                e1Owners.add((T) currentE1Owner);
            }
            currentE1Owner = currentE1Owner.getOwner();
        }

        // Navigate on e2 owners
        Element currentE2Owner = e2;
        while (currentE2Owner != null) {
            if (e1Owners.contains(currentE2Owner)) {
                return Optional.of(expectedType.cast(currentE2Owner));
            }
            currentE2Owner = currentE2Owner.getOwner();
        }

        return Optional.empty();
    }

    /**
     * Gets the value expression of a feature (Value of the FeatureValue owned by this feature).
     *
     * @param feature
     *            a non-null feature
     * @return an optional expression
     */
    public Optional<Expression> getValueExpression(Feature feature) {
        return feature.getOwnedRelationship().stream()
                .filter(FeatureValue.class::isInstance)
                .map(FeatureValue.class::cast)
                .findFirst()
                .map(FeatureValue::getValue);
    }

    /**
     * Finds the most specific inherited default values for a non-empty feature chain, preserving their initialization flags.
     * The last feature contributes its own default when the chain requires a local redefinition.
     * Independent sources can contribute multiple defaults. The result order is unspecified.
     *
     * @param context
     *            the type from which the chain is accessed
     * @param chain
     *            the feature chain in traversal order
     * @return the default values whose sources are not redefined by another source with a default
     */
    public List<FeatureValue> getMostSpecificInheritedDefaultValues(Type context, List<Feature> chain) {
        Feature lastFeature = chain.getLast();
        boolean includeLastFeature = new RequiresRedefinitionFeatureChainPredicate().test(context, chain);
        Map<Feature, FeatureValue> defaults = new HashMap<>();
        for (Feature source : lastFeature.allRedefinedFeatures()) {
            if (source != lastFeature || includeLastFeature) {
                source.getOwnedRelationship().stream()
                        .filter(FeatureValue.class::isInstance)
                        .map(FeatureValue.class::cast)
                        .filter(value -> value.isIsDefault() && value.getValue() != null)
                        .findFirst()
                        .ifPresent(value -> defaults.put(source, value));
            }
        }
        return this.getMostSpecificFeatures(defaults.keySet()).stream()
                .map(defaults::get)
                .toList();
    }

    /**
     * Finds the candidates that are not redefined by any other candidate.
     * Each reachable feature's direct redefinitions are read at most once across all candidates.
     *
     * @param candidates
     *            the features to compare
     * @return the most specific candidates in unspecified order
     */
    public List<Feature> getMostSpecificFeatures(Set<Feature> candidates) {
        if (candidates.size() < 2) {
            return List.copyOf(candidates);
        }
        Set<Feature> mostSpecific = new HashSet<>(candidates);
        Set<Feature> visited = new HashSet<>();
        Deque<Feature> pending = new ArrayDeque<>(candidates);
        while (!pending.isEmpty()) {
            Feature current = pending.removeFirst();
            if (visited.add(current)) {
                for (Redefinition redefinition : current.getOwnedRedefinition()) {
                    Feature redefined = redefinition.getRedefinedFeature();
                    if (redefined != null && redefined != current) {
                        mostSpecific.remove(redefined);
                        pending.addLast(redefined);
                    }
                }
            }
        }
        return List.copyOf(mostSpecific);
    }

    /**
     * Finds the feature that represents a previously selected feature in an accessing context.
     * The selected feature is returned when it is still accessible, whether locally owned or inherited.
     * Otherwise, its unique local redefinition is returned, including redefinitions through intermediate features.
     * No feature is returned when the selection is no longer accessible and has no unique local replacement.
     * The model is left unchanged.
     *
     * @param context
     *            the non-null type from which the selected feature is accessed
     * @param source
     *            the non-null previously selected feature
     * @return the accessible selected feature or its unique local redefinition, or an empty optional if the selection
     *         is unavailable or its replacement is ambiguous
     */
    public Optional<Feature> resolveEffectiveFeature(Type context, Feature source) {
        List<FeatureMembership> memberships = context.getFeatureMembership();
        if (memberships.stream().anyMatch(membership -> membership.getOwnedMemberFeature() == source)) {
            return Optional.of(source);
        }
        List<Feature> replacements = memberships.stream()
                .filter(membership -> membership.getOwningType() == context)
                .map(FeatureMembership::getOwnedMemberFeature)
                .filter(Objects::nonNull)
                .filter(feature -> feature.allRedefinedFeatures().contains(source))
                .limit(2) // Two candidates are enough to establish that the replacement is ambiguous.
                .toList();
        Optional<Feature> result = Optional.empty();
        if (replacements.size() == 1) {
            result = Optional.of(replacements.getFirst());
        }
        return result;
    }

    /**
     * Gets the {@link FeatureValue} from a {@link Feature} or a {@link FeatureValue}.
     *
     * @param self
     *            a {@link FeatureValue} or {@link Feature}
     * @return a {@link FeatureValue} or <code>null</code>
     */
    public FeatureValue getFeatureValue(Element self) {
        FeatureValue result = null;
        if (self instanceof FeatureValue featureValue && featureValue.getValue() != null) {
            result = featureValue;
        } else if (self instanceof Feature feature) {
            result = feature.getOwnedRelationship().stream()
                    .filter(FeatureValue.class::isInstance)
                    .map(FeatureValue.class::cast)
                    .findFirst()
                    .orElse(null);
        }
        return result;
    }

    /**
     * Get the target of a {@link FeatureValue} edge.
     *
     * @param featureValue
     *            a feature value
     * @return the target feature or {@code null}
     */
    public Feature getFeatureValueTarget(FeatureValue featureValue) {
        Expression value = featureValue.getValue();
        Feature result = null;
        if (!featureValue.isIsDefault()) {
            if (value instanceof FeatureChainExpression featureChainExpression) {
                Feature targetFeature = featureChainExpression.getTargetFeature();
                if (targetFeature != null) {
                    result = targetFeature.getFeatureTarget();
                }
            } else if (value instanceof FeatureReferenceExpression featureReferenceExpression) {
                result = featureReferenceExpression.getReferent();
            }
        }
        return result;
    }

    /**
     * Returns the framed concern target of {@link FramedConcernMembership}.
     * <p>
     *     It returns a concern when the framed concern membership owned concern is subsetted by another concern.
     * </p>
     *
     * @param framedConcernMembership
     *               The framed concern membership
     * @return the framed concern target of {@link FramedConcernMembership}
     */
    public ConcernUsage getFramedConcernTarget(FramedConcernMembership framedConcernMembership) {
        if (framedConcernMembership.getOwnedConcern() != framedConcernMembership.getReferencedConcern()) {
            return framedConcernMembership.getReferencedConcern();
        }
        return null;
    }

    /**
     * Returns the requirement constraint target of {@link RequirementConstraintMembership}.
     * <p>
     *     It returns a constraint when the requirement constraint membership owned constraint is subsetted by another constraint.
     * </p>
     *
     * @param requirementConstraintMembership
     *               The requirement constraint membership
     * @return the requirement constraint target of {@link RequirementConstraintMembership}
     */
    public ConstraintUsage getRequirementConstraintTarget(RequirementConstraintMembership requirementConstraintMembership) {
        if (requirementConstraintMembership.getOwnedConstraint() != requirementConstraintMembership.getReferencedConstraint()) {
            return requirementConstraintMembership.getReferencedConstraint();
        }
        return null;
    }

    /**
     * Checks whether a transition targets a state.
     *
     * @param transition
     *            a transition
     * @return {@code true} if the transition targets a state
     */
    public boolean isTransitionUsageForState(TransitionUsage transition) {
        return transition.getTarget() instanceof StateUsage;
    }

    /**
     * Get the {@link ResultExpressionMembership} contained inside a given {@link Namespace}.
     *
     * @param namespace
     *            a given {@link Namespace}.
     * @return a {@link ResultExpressionMembership}, or <code>null</code> if not found.
     */
    public ResultExpressionMembership getResultExpressionMembership(Namespace namespace) {
        return namespace.getOwnedMembership().stream()
                .filter(ResultExpressionMembership.class::isInstance)
                .map(ResultExpressionMembership.class::cast)
                .findFirst()
                .orElse(null);
    }

    private List<Feature> getConnectorEdgeFeatures(Connector connector) {
        return connector.getOwnedFeatureMembership().stream()
                .filter(EndFeatureMembership.class::isInstance)
                .map(EndFeatureMembership.class::cast)
                .flatMap(endFeatureMembership -> endFeatureMembership.getOwnedRelatedElement().stream())
                .filter(Feature.class::isInstance)
                .map(Feature.class::cast)
                .toList();
    }

    private Element getFeatureElement(Feature feature) {
        var reference = feature.getOwnedReferenceSubsetting();
        if (reference != null) {
            return this.resolveFeatureElement(reference.getReferencedFeature());
        }
        return null;
    }

    private Usage resolveFeatureElement(Feature feature) {
        Usage result = null;
        if (feature instanceof Usage usage) {
            result = usage;
        } else if (feature != null) {
            Optional<FeatureChaining> lastChaining = feature.getOwnedRelationship().stream()
                    .filter(FeatureChaining.class::isInstance)
                    .map(FeatureChaining.class::cast)
                    .reduce((acc, element) -> element);
            if (lastChaining.isPresent()) {
                result = lastChaining.get().getTarget().stream()
                        .filter(Usage.class::isInstance)
                        .map(Usage.class::cast)
                        .findFirst()
                        .orElse(null);
            }
        }
        return result;
    }

    /**
     * Retrieves framed {@link ConcernUsage} of the given element.
     * <p>
     *     The {@link RequirementUsage#getFramedConcern()} and {@link RequirementDefinition#getFramedConcern()}
     *     are not suitable because they collect inherited framed concerns as well owned ones.
     *     We are only looking for directly owned framed concerns of the given requirement.
     * </p>
     *
     * @param namespace
     *         Could be a {@link RequirementUsage} or a {@link RequirementDefinition}
     * @return the list of owned framed concern of the given requirement.
     */
    public List<ConcernUsage> getFramedConcerns(Namespace namespace) {
        List<ConcernUsage> framedConcerns = new ArrayList<>();
        if (namespace instanceof RequirementUsage || namespace instanceof RequirementDefinition) {
            namespace.getOwnedRelationship().stream()
                    .filter(FramedConcernMembership.class::isInstance)
                    .map(FramedConcernMembership.class::cast)
                    .map(FramedConcernMembership::getOwnedConcern)
                    .forEach(framedConcerns::add);
        }
        return framedConcerns;
    }

    /**
     * Retrieves interface ends ({@link PortUsage}) of the given {@link InterfaceDefinition}.
     * <p>
     *     The {@link InterfaceDefinition#getInterfaceEnd()} is not suitable because it collects inherited interface ends as well.
     *     We are only looking for direct owned interface ends of the given {@link InterfaceDefinition}.
     * </p>
     * @param interfaceDefinition an {@link InterfaceDefinition}
     * @return the list of {@link PortUsage} defined as end of the given interface.
     */
    public List<PortUsage> getInterfaceEnds(InterfaceDefinition interfaceDefinition) {
        List<PortUsage> interfaceEnds = new ArrayList<>();
        interfaceDefinition.getOwnedFeature().stream()
                .filter(Feature::isIsEnd)
                .filter(PortUsage.class::isInstance)
                .map(PortUsage.class::cast)
                .forEach(interfaceEnds::add);
        return interfaceEnds;
    }

    /**
     * Retrieves actors of the given element.
     * <p>
     * The {@link CaseDefinition#getActorParameter()}, {@link CaseUsage#getActorParameter()},
     * {@link RequirementDefinition#getActorParameter()} and {@link RequirementUsage#getActorParameter()}
     * *     are not suitable because they collect inherited actors as well as owned ones.
     * *     We are only looking for directly owned actors of the given element.
     * </p>
     *
     * @param namespace
     *         an element that could own an actor.
     *         It could be {@link CaseDefinition}, {@link CaseUsage}, {@link RequirementDefinition} or {@link RequirementUsage}.
     * @return the list of actor owned by the given element.
     */
    public List<PartUsage> getActors(Namespace namespace) {
        List<PartUsage> actors = new ArrayList<>();
        if (this.canContainActor(namespace)) {
            namespace.getOwnedRelationship().stream()
                    .filter(ActorMembership.class::isInstance)
                    .map(ActorMembership.class::cast)
                    .map(ActorMembership::getOwnedActorParameter)
                    .forEach(actors::add);
        }
        return actors;
    }

    private boolean canContainActor(Namespace namespace) {
        return namespace instanceof CaseDefinition ||
                namespace instanceof CaseUsage ||
                namespace instanceof RequirementDefinition ||
                namespace instanceof RequirementUsage;
    }
}
