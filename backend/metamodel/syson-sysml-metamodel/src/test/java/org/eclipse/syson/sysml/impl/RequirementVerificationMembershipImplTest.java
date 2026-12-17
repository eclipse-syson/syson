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
package org.eclipse.syson.sysml.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.ConstraintUsage;
import org.eclipse.syson.sysml.RequirementConstraintKind;
import org.eclipse.syson.sysml.RequirementConstraintMembership;
import org.eclipse.syson.sysml.RequirementUsage;
import org.eclipse.syson.sysml.RequirementVerificationMembership;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.util.ModelBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests derived requirement verification membership features.
 *
 * @author brian
 */
public class RequirementVerificationMembershipImplTest {

    private ModelBuilder builder;

    @BeforeEach
    public void setUp() {
        this.builder = new ModelBuilder();
    }

    /**
     * A verification membership is a requirement, including after unset, while an ordinary constraint membership keeps
     * the assumption default.
     */
    @Test
    public void kindDefaultsToRequirement() {
        RequirementVerificationMembership membership = SysmlFactory.eINSTANCE.createRequirementVerificationMembership();
        assertThat(membership.getKind()).isEqualTo(RequirementConstraintKind.REQUIREMENT);
        assertThat(membership.eIsSet(SysmlPackage.eINSTANCE.getRequirementConstraintMembership_Kind())).isTrue();

        membership.setKind(null);
        assertThat(membership.getKind()).isEqualTo(RequirementConstraintKind.REQUIREMENT);
        membership.eUnset(SysmlPackage.eINSTANCE.getRequirementConstraintMembership_Kind());
        assertThat(membership.getKind()).isEqualTo(RequirementConstraintKind.REQUIREMENT);

        RequirementConstraintMembership constraintMembership = SysmlFactory.eINSTANCE.createRequirementConstraintMembership();
        assertThat(constraintMembership.getKind()).isEqualTo(RequirementConstraintKind.ASSUMPTION);
        assertThat(constraintMembership.eIsSet(SysmlPackage.eINSTANCE.getRequirementConstraintMembership_Kind())).isFalse();
    }

    /**
     * The owned requirement is the first owned requirement usage, and it is also the member element.
     */
    @Test
    public void ownedRequirementAndMemberElement() {
        RequirementVerificationMembership membership = SysmlFactory.eINSTANCE.createRequirementVerificationMembership();
        assertThat(membership.getOwnedRequirement()).isNull();
        assertThat(membership.getMemberElement()).isNull();

        ConstraintUsage constraint = SysmlFactory.eINSTANCE.createConstraintUsage();
        RequirementUsage first = SysmlFactory.eINSTANCE.createRequirementUsage();
        RequirementUsage second = SysmlFactory.eINSTANCE.createRequirementUsage();
        membership.getOwnedRelatedElement().add(constraint);
        membership.getOwnedRelatedElement().add(first);
        membership.getOwnedRelatedElement().add(second);

        assertThat(membership.getOwnedRequirement()).isSameAs(first);
        assertThat(membership.getOwnedConstraint()).isSameAs(first);
        assertThat(membership.getOwnedMemberFeature()).isSameAs(first);
        assertThat(membership.getMemberElement()).isSameAs(first);
        assertThat(membership.eGet(SysmlPackage.eINSTANCE.getRequirementVerificationMembership_OwnedRequirement())).isSameAs(first);
    }

    /**
     * The basic getter keeps an owned requirement proxy, and the public getter resolves it.
     */
    @Test
    public void ownedRequirementProxy() {
        RequirementUsage resolved = SysmlFactory.eINSTANCE.createRequirementUsage();
        RequirementVerificationMembershipImpl membership = new RequirementVerificationMembershipImpl() {
            /**
             * Resolves the test proxy to the expected requirement.
             *
             * @param proxy
             *            the requirement proxy
             * @return the resolved requirement
             */
            @Override
            public EObject eResolveProxy(InternalEObject proxy) {
                return resolved;
            }
        };
        RequirementUsage proxy = SysmlFactory.eINSTANCE.createRequirementUsage();
        ((InternalEObject) proxy).eSetProxyURI(URI.createURI("test:/requirement"));
        membership.getOwnedRelatedElement().add(proxy);

        assertThat(membership.basicGetOwnedRequirement()).isSameAs(proxy);
        assertThat(membership.getOwnedRequirement()).isSameAs(resolved);
        assertThat(membership.eGet(SysmlPackage.eINSTANCE.getRequirementVerificationMembership_OwnedRequirement(), false)).isSameAs(proxy);
    }

    /**
     * Without a reference subsetting, the verified requirement is the owned requirement.
     * A reference to a requirement usage selects that target, and a reference to another feature does not.
     */
    @Test
    public void verifiedRequirement() {
        RequirementVerificationMembership membership = SysmlFactory.eINSTANCE.createRequirementVerificationMembership();
        RequirementUsage owned = SysmlFactory.eINSTANCE.createRequirementUsage();
        owned.setDeclaredName("owned");
        membership.getOwnedRelatedElement().add(owned);
        assertThat(membership.getVerifiedRequirement()).isSameAs(owned);
        assertThat(membership.getReferencedConstraint()).isSameAs(owned);

        RequirementUsage referenced = SysmlFactory.eINSTANCE.createRequirementUsage();
        referenced.setDeclaredName("R");
        this.builder.addReferenceSubsetting(owned, referenced);
        assertThat(membership.getVerifiedRequirement()).isSameAs(referenced);
        assertThat(membership.getReferencedConstraint()).isSameAs(referenced);
        assertThat(membership.eGet(SysmlPackage.eINSTANCE.getRequirementVerificationMembership_VerifiedRequirement())).isSameAs(referenced);

        AttributeUsage otherFeature = SysmlFactory.eINSTANCE.createAttributeUsage();
        RequirementUsage typedOnly = SysmlFactory.eINSTANCE.createRequirementUsage();
        RequirementVerificationMembership otherMembership = SysmlFactory.eINSTANCE.createRequirementVerificationMembership();
        otherMembership.getOwnedRelatedElement().add(typedOnly);
        this.builder.addReferenceSubsetting(typedOnly, otherFeature);
        assertThat(otherMembership.getVerifiedRequirement()).isSameAs(typedOnly);
    }
}
