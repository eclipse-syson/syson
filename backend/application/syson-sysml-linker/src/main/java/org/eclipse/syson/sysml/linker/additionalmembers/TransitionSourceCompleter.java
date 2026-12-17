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
package org.eclipse.syson.sysml.linker.additionalmembers;

import java.util.List;

import org.eclipse.emf.ecore.InternalEObject;
import org.omg.sysml.lang.sysml.Behavior;
import org.omg.sysml.lang.sysml.Connector;
import org.omg.sysml.lang.sysml.Element;
import org.omg.sysml.lang.sysml.Feature;
import org.omg.sysml.lang.sysml.FlowUsage;
import org.omg.sysml.lang.sysml.Membership;
import org.omg.sysml.lang.sysml.ParameterMembership;
import org.omg.sysml.lang.sysml.Relationship;
import org.omg.sysml.lang.sysml.Step;
import org.omg.sysml.lang.sysml.SysMLFactory;
import org.omg.sysml.lang.sysml.SysMLPackage;
import org.omg.sysml.lang.sysml.TransitionUsage;
import org.omg.sysml.lang.sysml.Type;

/**
 * Completes the source membership of a transition usage.
 * <p>
 * This rule only depends on the stable containment order of memberships in the transition's owning type. It can run
 * after parsing and before linking. It must run before {@link TransitionLinkCompleter}, which consumes the derived
 * transition source.
 * </p>
 *
 * @author Arthur Daussy
 */
public final class TransitionSourceCompleter {

    /**
     * Creates a completer.
     */
    public TransitionSourceCompleter() {
        // Stateless completer.
    }

    /**
     * Completes the source membership if it is absent or empty.
     *
     * @param transition
     *            the transition to complete
     */
    public void completeSource(TransitionUsage transition) {
        List<Membership> memberships = this.ownedMemberships(transition);
        Feature source = this.getPreviousFeature(transition);
        if (memberships.isEmpty() || memberships.get(0) instanceof ParameterMembership) {
            Membership membership = SysMLFactory.eINSTANCE.createMembership();
            membership.setMemberElement(source);
            transition.getOwnedRelationship().add(0, membership);
        } else if (memberships.get(0).eGet(SysMLPackage.Literals.MEMBERSHIP__MEMBER_ELEMENT, false) == null) {
            memberships.get(0).setMemberElement(source);
        }
    }

    /**
     * Gets the memberships stored directly in a transition.
     *
     * @param transition
     *            the transition to inspect
     * @return the owned memberships in containment order
     */
    private List<Membership> ownedMemberships(TransitionUsage transition) {
        return transition.getOwnedRelationship().stream().filter(Membership.class::isInstance)
                .map(Membership.class::cast).toList();
    }

    /**
     * Gets the {@link Feature} preceding a transition.
     *
     * @param transition
     *            the {@link TransitionUsage}
     * @return the {@link Feature} preceding a transition
     */
    private Feature getPreviousFeature(TransitionUsage transition) {
        Type owner = this.getOwningType(transition);
        Feature previousFeature = null;
        if (owner != null) {
            Relationship owningRelationship = transition.getOwningRelationship();
            List<Relationship> relationships = owner.getOwnedRelationship();
            for (int index = relationships.indexOf(owningRelationship) - 1; index >= 0 && previousFeature == null; index--) {
                Relationship relationship = relationships.get(index);
                if (relationship instanceof Membership membership) {
                    Object member = membership.eGet(SysMLPackage.Literals.MEMBERSHIP__MEMBER_ELEMENT, false);
                    if (member instanceof Feature previous && this.isValidPreviousFeature(previous)) {
                        previousFeature = previous;
                    }
                }
            }
        }
        return previousFeature;
    }

    /**
     * Tells if a feature can precede a transition.
     * 
     * @param feature
     *            the {@link Feature}
     * @return <code>true</code> if a feature can precede a transition, <code>false</code> otherwise
     */
    private boolean isValidPreviousFeature(Feature feature) {
        boolean valid = !this.isProxy(feature);
        if (valid) {
            valid = !this.isParameter(feature);
        }
        if (valid) {
            valid = !(feature instanceof TransitionUsage);
        }
        if (valid && feature instanceof Connector) {
            valid = this.isMessageConnection(feature);
        }
        return valid;
    }

    /**
     * Gets the type that owns the given {@link Feature}.
     * 
     * @param feature
     *            the {@link Feature}
     * @return the type that owns the given {@link Feature}
     */
    private Type getOwningType(Feature feature) {
        Relationship owningRelationship = feature.getOwningRelationship();
        Element owner = null;
        if (owningRelationship != null) {
            owner = owningRelationship.getOwningRelatedElement();
        }
        Type owningType = null;
        if (owner instanceof Type type) {
            owningType = type;
        }
        return owningType;
    }

    /**
     * Tells if the given {@link Feature} is a parameter.
     * 
     * @param feature
     *            the {@link Feature}
     * @return <code>true</code> if the given {@link Feature} is a parameter, <code>false</code> otherwise
     */
    private boolean isParameter(Feature feature) {
        Type owningType = this.getOwningType(feature);
        return (owningType instanceof Behavior || owningType instanceof Step) && feature.getDirection() != null;
    }

    /**
     * Tells if the given {@link Feature} is a message connection.
     * 
     * @param feature
     *            the {@link Feature}
     * @return <code>true</code> if the given {@link Feature} is a message connection, <code>false</code> otherwise
     */
    private boolean isMessageConnection(Feature feature) {
        return feature instanceof FlowUsage && feature.getOwnedFeature().stream().noneMatch(Feature::isEnd);
    }

    /**
     * Tells if the given {@link Feature} is an unresolved proxy.
     * 
     * @param feature
     *            the {@link Feature}
     * @return <code>true</code> if the given {@link Feature} is an unresolved proxy, <code>false</code> otherwise
     */
    private boolean isProxy(Feature feature) {
        return feature instanceof InternalEObject internal && internal.eIsProxy();
    }
}
