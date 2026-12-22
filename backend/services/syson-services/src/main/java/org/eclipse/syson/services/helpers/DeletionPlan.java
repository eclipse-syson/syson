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
package org.eclipse.syson.services.helpers;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature.Setting;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.services.RelatedElementsSwitch;
import org.eclipse.syson.services.api.IDeletionMessageService;
import org.eclipse.syson.sysml.Behavior;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReturnParameterMembership;
import org.eclipse.syson.sysml.Step;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.helper.NameHelper;
import org.eclipse.syson.util.SysONEcoreUtil;

/**
 * Plans and executes the deletion of a SysML element, its containing {@link Membership} when present, and affected
 * related elements. Containment and incoming feature dependencies are collected until the deletion scope is stable,
 * so that redirections preserve references only between surviving elements.
 * <p>
 * Each instance represents one deletion operation and retains its traversal state. Create it immediately before
 * calling {@link #execute()} once; the model must remain unchanged between construction and execution.
 * Discovery of incoming references requires the editing context's {@link ECrossReferenceAdapter}.
 * </p>
 *
 * @author Arthur Daussy
 */
public final class DeletionPlan {

    /** The requested element can be cleared only when it was selected directly. */
    private final Element selectedElement;

    private final IDeletionMessageService messageService;

    /** Publishes feedback for local parameter configuration actually cleared by this plan. */
    private final IFeedbackMessageService feedbackMessageService;

    /**
     * Finds direct redefining features for the deletion cascade and for detecting redefinition cycles.
     */
    private final FeatureDependencyAnalysis dependencyAnalysis;

    /**
     * Objects passed to recursive deletion. Each root covers its entire containment subtree, including descendants
     * that have yet to be visited.
     */
    private final Set<EObject> deletionRoots = new LinkedHashSet<>();

    /**
     * Objects already visited during collection. Prevents repeated work when containment and inverse references lead
     * to the same object or when inverse references form a cycle.
     */
    private final Set<EObject> visitedObjects = new HashSet<>();

    /**
     * Work queue shared by containment and cascade traversal. It holds newly scheduled deletion roots and descendants
     * to visit for further related objects and feature dependents.
     */
    private final Deque<EObject> pendingObjects = new ArrayDeque<>();

    /**
     * Incoming redefinitions discovered while visiting the deletion scope. Kept for {@link #planRedirections()} to
     * decide whether to redirect them or remove them based on the scope at that point.
     */
    private final Set<Redefinition> incomingRedefinitions = new LinkedHashSet<>();

    /**
     * Features visited in the complete deletion scope, used to distinguish removed cycles from cycles with survivors.
     */
    private final Set<Feature> deletedFeatures = new LinkedHashSet<>();

    /**
     * Replacement target for each redefinition selected for redirection. Rebuilt by {@link #planRedirections()} and
     * applied only after the deletion scope is stable.
     */
    private final Map<Redefinition, Feature> redirections = new LinkedHashMap<>();

    /**
     * Creates a deletion plan without traversing or modifying the model.
     *
     * @param element
     *            the non-null element requested for deletion
     * @param feedbackMessageService
     *            a feedback message service used to report information to the user
     * @param messageService
     *            the non-null provider of customizable deletion messages
     */
    public DeletionPlan(Element element, IFeedbackMessageService feedbackMessageService, IDeletionMessageService messageService) {
        this.messageService = Objects.requireNonNull(messageService);
        this.selectedElement = Objects.requireNonNull(element);
        this.feedbackMessageService = Objects.requireNonNull(feedbackMessageService);
        this.dependencyAnalysis = new FeatureDependencyAnalysis();
    }

    /**
     * Computes the complete deletion scope, redirects surviving incoming redefinitions, then removes the scheduled
     * objects and their cross-references. Features without redefinition targets cascade to their transitive
     * redefining features, including features declared directly in packages. Features with one distinct target
     * allow redirection to a surviving target. If there is no usable replacement, the incoming relationship is removed.
     * After deletion, redirected relationships that duplicate existing stored mappings are removed.
     * The remaining redirected relationships are evaluated together for each feature, including parameters,
     * and removed when inference in the final model recovers all their targets.
     * A selected intermediate parameter keeps its position while its local configuration is cleared.
     * A cycle with a surviving feature in the affected incoming dependency graph cancels the entire operation before
     * any model changes. Cycles fully contained in the final deletion scope do not prevent deletion.
     * <p>
     * Deletion takes priority over redirection: only relationships outside the final scope may be retargeted.
     * This method mutates the model and must be called only once per instance.
     * </p>
     *
     * @return the blocking cycle in redefining-to-redefined order, starting and ending at a surviving feature,
     *         when deletion is cancelled without modifying the model; an empty list after successful deletion
     */
    public List<Feature> execute() {
        Feature parameterToClear = this.planParameterClear();
        if (parameterToClear == null) {
            this.scheduleDeletion(this.getDeletionRoot(this.selectedElement));
        }
        while (!this.pendingObjects.isEmpty()) {
            this.collectRelatedElements();
            this.planRedirections();
        }
        List<Feature> cycle = this.dependencyAnalysis.findSurvivingRedefinitionCycle(this.deletedFeatures);
        if (!cycle.isEmpty()) {
            return cycle;
        }
        String clearedParameterName = null;
        if (parameterToClear != null && !this.isScheduledForDeletion(parameterToClear)) {
            clearedParameterName = this.clearParameterNames(parameterToClear);
        }
        this.redirections.forEach(Redefinition::setRedefinedFeature);
        SysONEcoreUtil.deleteAll(this.deletionRoots, true);
        this.removeRedundantRedirections();
        if (clearedParameterName != null) {
            String message = this.messageService.getParameterConfigurationClearedMessage(clearedParameterName);
            this.feedbackMessageService.addFeedbackMessage(new Message(message, MessageLevel.WARNING));
        }
        return List.of();
    }

    /**
     * Drains the pending containment traversal and collects affected inverse relationships once per object.
     * A root feature adds its transitive redefining features to the same
     * traversal, so their subtrees are collected before planning redirections. Incoming redefinitions remain
     * candidates until their targets can be resolved against the complete deletion scope.
     */
    private void collectRelatedElements() {
        while (!this.pendingObjects.isEmpty()) {
            EObject current = this.pendingObjects.removeFirst();
            if (this.visitedObjects.add(current)) {
                this.pendingObjects.addAll(current.eContents());
                ECrossReferenceAdapter adapter = ECrossReferenceAdapter.getCrossReferenceAdapter(current);
                Collection<Setting> settings = List.of();
                if (adapter != null) {
                    settings = adapter.getInverseReferences(current);
                }
                for (Setting setting : settings) {
                    Set<EObject> related = new RelatedElementsSwitch(setting.getEStructuralFeature()).doSwitch(setting.getEObject());
                    for (EObject object : related) {
                        if (object instanceof Redefinition redefinition) {
                            this.incomingRedefinitions.add(redefinition);
                        } else {
                            this.scheduleDeletion(object);
                        }
                    }
                }
                if (current instanceof Feature feature) {
                    this.deletedFeatures.add(feature);
                    if (this.getRedefinitionTargets(feature).isEmpty()) {
                        for (Feature dependent : this.findFeatureAndDependents(feature)) {
                            this.scheduleDeletion(this.getDeletionRoot(dependent));
                        }
                    }
                }
            }
        }
    }

    /**
     * Follows incoming explicit and implicit redefinitions transitively, visiting each feature once even in
     * cycles. Containment is handled separately by {@link #collectRelatedElements()}.
     *
     * @param feature
     *            the feature from which dependency traversal starts
     * @return the starting feature and its reachable redefining features, in discovery order
     */
    private Set<Feature> findFeatureAndDependents(Feature feature) {
        Set<Feature> visited = new LinkedHashSet<>();
        Deque<Feature> pending = new ArrayDeque<>();
        pending.add(feature);
        while (!pending.isEmpty()) {
            Feature current = pending.removeFirst();
            if (visited.add(current)) {
                pending.addAll(this.dependencyAnalysis.findDirectDependents(current));
            }
        }
        return visited;
    }

    /**
     * Finds a replacement target for an explicit incoming redefinition whose redefining feature survives.
     * A unique outgoing target permits repair, including an implicit target. Cycle detection in
     * {@link #execute()} prevents applying a plan with cyclic incoming dependencies involving survivors.
     *
     * @param relationship
     *            the incoming relationship being considered for repair
     * @return the surviving replacement target, or null when the relationship has no usable replacement
     */
    private Feature findRedirectionTarget(Redefinition relationship) {
        Feature feature = relationship.getRedefinedFeature();
        Feature dependent = relationship.getRedefiningFeature();
        if (feature == null || dependent == null || dependent.eIsProxy()) {
            return null;
        }
        Feature target = null;
        if (!relationship.isIsImplied() && !this.isScheduledForDeletion(dependent)) {
            target = this.findSurvivingRedefinitionTarget(feature);
        }
        return target;
    }

    /**
     * Follows unique redefinition targets until the first target outside the deletion scope.
     * A repeated feature ends the search if the traversal cycles among features scheduled for deletion.
     *
     * @param feature
     *            the deleted feature whose outgoing redefinition chain is followed
     * @return the first surviving target, or null if the search ends before reaching one
     */
    private Feature findSurvivingRedefinitionTarget(Feature feature) {
        Set<Feature> visited = new HashSet<>();
        visited.add(feature);
        Feature current = feature;
        List<Feature> targets = this.getRedefinitionTargets(current);
        while (targets.size() == 1) {
            Feature target = targets.getFirst();
            if (target == null || target.eIsProxy() || !visited.add(target)) {
                break;
            }
            if (!this.isScheduledForDeletion(target)) {
                return target;
            }
            current = target;
            targets = this.getRedefinitionTargets(current);
        }
        return null;
    }

    /**
     * Includes the containing membership in semantic deletion so that removing its element does not leave an
     * empty membership behind.
     *
     * @param element
     *            the element to remove
     * @return its containing membership, or the element itself when its container is not a membership
     */
    private EObject getDeletionRoot(Element element) {
        EObject root = element;
        if (element.eContainer() instanceof Membership membership) {
            root = membership;
        }
        return root;
    }

    /**
     * Gets distinct outgoing redefinition targets from the metamodel's semantic specializations, including
     * implicit redefinitions of ordinary features and parameters.
     *
     * @param feature
     *            the feature whose targets are requested
     * @return the distinct targets in relationship order, including null for an incomplete relationship
     */
    private List<Feature> getRedefinitionTargets(Feature feature) {
        // getOwnedRedefinition() only infers parameter redefinitions to avoid recursive name resolution.
        // Deletion also needs implicit role targets, such as a state's entry action, exposed by getOwnedSpecialization() and not getOwnedRedefinition().
        return feature.getOwnedSpecialization().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .map(Redefinition::getRedefinedFeature)
                .distinct()
                .toList();
    }

    /**
     * Schedules only the local content of a selected redefined parameter when removing the parameter itself
     * would shift a later redefinition in the same ordinary parameter list. Return parameters have their own slot.
     *
     * @return the parameter to keep in place, or null if normal deletion applies
     */
    private Feature planParameterClear() {
        if (this.selectedElement instanceof Feature parameter && this.isParameter(parameter)
                && !(parameter.getOwningFeatureMembership() instanceof ReturnParameterMembership) && !this.getRedefinitionTargets(parameter).isEmpty()) {
            boolean afterSelected = false;
            for (Feature local : parameter.getOwningType().getOwnedFeature()) {
                if (local == parameter) {
                    afterSelected = true;
                } else if (afterSelected && this.isParameter(local) && !(local.getOwningFeatureMembership() instanceof ReturnParameterMembership)
                        && !this.getRedefinitionTargets(local).isEmpty()) {
                    parameter.getOwnedRelationship().stream().filter(relationship -> !(relationship instanceof Redefinition)).forEach(this::scheduleDeletion);
                    return parameter;
                }
            }
        }
        return null;
    }

    /**
     * Clears the local names and obtains the warning label before those names revert to inherited ones.
     *
     * @param parameter
     *            the parameter remaining in the signature
     * @return the label to report, or null if the parameter was already clear
     */
    private String clearParameterNames(Feature parameter) {
        String name = parameter.getDeclaredName();
        String shortName = parameter.getDeclaredShortName();
        boolean hasLocalContent = parameter.getOwnedRelationship().stream().anyMatch(relationship -> !(relationship instanceof Redefinition));
        if (name == null && shortName == null && !hasLocalContent) {
            return null;
        }
        String label = this.findQualifiedParameterLabel(parameter);
        parameter.setDeclaredName(null);
        parameter.setDeclaredShortName(null);
        return label;
    }

    /**
     * Builds the feedback label from the parameter's local containment path. Each segment can inherit its
     * name through redefinition, including an unnamed local parameter.
     *
     * @param parameter
     *            the parameter being cleared
     * @return the printable path up to the nearest unnamed owner, or a generic label if the parameter has no name
     */
    private String findQualifiedParameterLabel(Feature parameter) {
        Deque<String> segments = new ArrayDeque<>();
        Element current = parameter;
        while (current != null) {
            String segment = NameHelper.toPrintableName(this.findDeclaredOrInheritedName(current), true);
            if (segment.isBlank()) {
                break;
            }
            segments.addFirst(segment);
            current = current.getOwner();
        }
        if (segments.isEmpty()) {
            return "unnamed parameter";
        }
        return String.join("::", segments);
    }

    /**
     * Resolves a label segment through the naming feature chain and stops at unresolved proxies or cycles.
     *
     * @param element
     *            the element whose declared or inherited name is needed
     * @return the first available name or short name, or null if none is available
     */
    private String findDeclaredOrInheritedName(Element element) {
        Set<Element> visited = new HashSet<>();
        Element current = element;
        while (current != null && !current.eIsProxy() && visited.add(current)) {
            String name = current.getDeclaredName();
            if (name == null) {
                name = current.getDeclaredShortName();
            }
            if (name != null) {
                return name;
            }
            if (current instanceof Feature feature) {
                current = feature.namingFeature();
            } else {
                break;
            }
        }
        return null;
    }

    /**
     * Identifies signature parameters, including return parameters whose
     * membership establishes their role independently of direction.
     *
     * @param feature
     *            the feature whose parameter role is checked
     * @return whether it is a return parameter or a directed feature owned by a behavior or step
     */
    private boolean isParameter(Feature feature) {
        Type owner = feature.getOwningType();
        return feature.getOwningFeatureMembership() instanceof ReturnParameterMembership
                || feature.getDirection() != null && (owner instanceof Behavior || owner instanceof Step);
    }

    /**
     * Checks containment against all scheduled roots, including roots whose contents have not yet been
     * traversed. This ensures that deletion takes priority over redirection as soon as a subtree is scheduled.
     *
     * @param object
     *            the object to check, or null
     * @return whether the object or one of its containers is a scheduled deletion root
     */
    private boolean isScheduledForDeletion(EObject object) {
        EObject current = object;
        while (current != null) {
            if (this.deletionRoots.contains(current)) {
                return true;
            }
            current = current.eContainer();
        }
        return false;
    }

    /**
     * Rebuilds repair decisions against the current deletion scope without mutating relationships. Incoming
     * relationships already in that scope require no repair; those without a usable replacement are scheduled
     * for cleanup. Such additions trigger another collection pass and recomputation before changes are applied.
     */
    private void planRedirections() {
        this.redirections.clear();
        for (Redefinition relationship : this.incomingRedefinitions) {
            if (!this.isScheduledForDeletion(relationship)) {
                Feature target = this.findRedirectionTarget(relationship);
                if (target == null) {
                    this.scheduleDeletion(relationship);
                } else {
                    this.redirections.put(relationship, target);
                }
            }
        }
    }

    /**
     * Removes duplicate redirected links and links recoverable by inference in the final model. Existing links
     * take precedence over redirected links. Each feature's remaining candidates are tested as a group because
     * explicit redefinitions may suppress inference. Temporary detachment is local to this operation and always
     * restored in original relationship order, including when inference throws; reference cleanup follows restoration.
     */
    private void removeRedundantRedirections() {
        Map<Feature, Set<Redefinition>> candidatesByFeature = new LinkedHashMap<>();
        for (Redefinition relationship : this.redirections.keySet()) {
            Feature feature = relationship.getRedefiningFeature();
            if (feature != null && relationship.eContainer() == feature) {
                candidatesByFeature.computeIfAbsent(feature, key -> new LinkedHashSet<>()).add(relationship);
            }
        }
        candidatesByFeature.forEach(this::removeRedundantRedirections);
    }

    /**
     * Cleans redirected links on one surviving feature without changing the inference engine's model reads.
     *
     * @param feature
     *            the surviving feature in the model after deletion
     * @param candidates
     *            its redirected stored relationships, the only links eligible for cleanup
     */
    private void removeRedundantRedirections(Feature feature, Set<Redefinition> candidates) {
        Set<Feature> retainedTargets = new HashSet<>();
        feature.getOwnedRelationship().stream()
                .filter(Redefinition.class::isInstance)
                .map(Redefinition.class::cast)
                .filter(link -> !candidates.contains(link))
                .forEach(link -> retainedTargets.add(link.getRedefinedFeature()));
        List<Redefinition> duplicates = candidates.stream()
                .filter(link -> !retainedTargets.add(link.getRedefinedFeature()))
                .toList();
        SysONEcoreUtil.deleteAll(duplicates, true);
        Map<Redefinition, Integer> positions = new LinkedHashMap<>();
        for (int index = 0; index < feature.getOwnedRelationship().size(); index++) {
            if (feature.getOwnedRelationship().get(index) instanceof Redefinition link && candidates.contains(link)) {
                positions.put(link, index);
            }
        }
        if (!positions.isEmpty()) {
            List<Feature> targets = positions.keySet().stream().map(Redefinition::getRedefinedFeature).toList();
            boolean implied;
            try {
                feature.getOwnedRelationship().removeAll(positions.keySet());
                implied = this.getRedefinitionTargets(feature).containsAll(targets);
            } finally {
                positions.forEach((link, index) -> feature.getOwnedRelationship().add(index, link));
            }
            if (implied) {
                SysONEcoreUtil.deleteAll(positions.keySet(), true);
            }
        }
    }

    /**
     * Adds a deletion root and queues its traversal unless an existing root already covers it by containment.
     * Previously scheduled descendant roots are retained; they still belong to the same deletion scope.
     *
     * @param object
     *            the object whose subtree must be removed
     */
    private void scheduleDeletion(EObject object) {
        if (!this.isScheduledForDeletion(object)) {
            this.deletionRoots.add(object);
            this.pendingObjects.add(object);
        }
    }
}
