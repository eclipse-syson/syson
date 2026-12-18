/*******************************************************************************
* Copyright (c) 2023, 2026 Obeo.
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

import java.util.Optional;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.syson.sysml.ConstraintUsage;
import org.eclipse.syson.sysml.RequirementConstraintKind;
import org.eclipse.syson.sysml.RequirementUsage;
import org.eclipse.syson.sysml.RequirementVerificationMembership;
import org.eclipse.syson.sysml.SysmlPackage;

/**
 * <!-- begin-user-doc --> An implementation of the model object '<em><b>Requirement Verification Membership</b></em>'.
 * <!-- end-user-doc -->
 * <p>
 * The following features are implemented:
 * </p>
 * <ul>
 * <li>{@link org.eclipse.syson.sysml.impl.RequirementVerificationMembershipImpl#getOwnedRequirement <em>Owned
 * Requirement</em>}</li>
 * <li>{@link org.eclipse.syson.sysml.impl.RequirementVerificationMembershipImpl#getVerifiedRequirement <em>Verified
 * Requirement</em>}</li>
 * </ul>
 *
 * @generated
 */
public class RequirementVerificationMembershipImpl extends RequirementConstraintMembershipImpl implements RequirementVerificationMembership {
    /**
     * <!-- begin-user-doc -->
     * SysML requires {@code kind = requirement}. The textual importer copies only features that are set on the pilot
     * object, and the pilot leaves this redefined default unset, so the value must be applied here rather than
     * inherited from {@link RequirementConstraintMembershipImpl}.
     * <!-- end-user-doc -->
     *
     * @generated NOT
     */
    protected RequirementVerificationMembershipImpl() {
        super();
        this.kind = RequirementConstraintKind.REQUIREMENT;
    }

    /**
     * <!-- begin-user-doc -->
     * {@code null} restores the verification default, {@code requirement}, rather than the assumption default of
     * {@link RequirementConstraintMembershipImpl}.
     * <!-- end-user-doc -->
     *
     * @generated NOT
     */
    @Override
    public void setKind(RequirementConstraintKind newKind) {
        super.setKind(newKind == null ? RequirementConstraintKind.REQUIREMENT : newKind);
    }

    /**
     * <!-- begin-user-doc --> <!-- end-user-doc -->
     *
     * @generated NOT
     */
    @Override
    public void eUnset(int featureID) {
        if (featureID == SysmlPackage.REQUIREMENT_CONSTRAINT_MEMBERSHIP__KIND) {
            super.setKind(RequirementConstraintKind.REQUIREMENT);
            return;
        }
        super.eUnset(featureID);
    }

    /**
     * <!-- begin-user-doc --> <!-- end-user-doc -->
     *
     * @generated
     */
    @Override
    protected EClass eStaticClass() {
        return SysmlPackage.eINSTANCE.getRequirementVerificationMembership();
    }

    /**
     * <!-- begin-user-doc --> <!-- end-user-doc -->
     *
     * @generated
     */
    @Override
    public RequirementUsage getOwnedRequirement() {
        RequirementUsage ownedRequirement = this.basicGetOwnedRequirement();
        return ownedRequirement != null && ownedRequirement.eIsProxy() ? (RequirementUsage) this.eResolveProxy((InternalEObject) ownedRequirement) : ownedRequirement;
    }

    /**
     * <!-- begin-user-doc -->
     * The first owned {@link RequirementUsage}, without resolving proxies.
     * <!-- end-user-doc -->
     *
     * @generated NOT
     */
    public RequirementUsage basicGetOwnedRequirement() {
        return this.getOwnedRelatedElement().stream()
                .filter(RequirementUsage.class::isInstance)
                .map(RequirementUsage.class::cast)
                .findFirst()
                .orElse(null);
    }

    /**
     * <!-- begin-user-doc --> <!-- end-user-doc -->
     *
     * @generated
     */
    @Override
    public RequirementUsage getVerifiedRequirement() {
        RequirementUsage verifiedRequirement = this.basicGetVerifiedRequirement();
        return verifiedRequirement != null && verifiedRequirement.eIsProxy() ? (RequirementUsage) this.eResolveProxy((InternalEObject) verifiedRequirement) : verifiedRequirement;
    }

    /**
     * <!-- begin-user-doc -->
     * The referenced requirement when the owned requirement subsets one, otherwise the owned requirement itself.
     * <!-- end-user-doc -->
     *
     * @generated NOT
     */
    public RequirementUsage basicGetVerifiedRequirement() {
        var ownedRequirement = this.getOwnedRequirement();
        return Optional.ofNullable(ownedRequirement)
                .map(RequirementUsage::referencedFeatureTarget)
                .filter(RequirementUsage.class::isInstance)
                .map(RequirementUsage.class::cast)
                .or(() -> Optional.ofNullable(ownedRequirement))
                .orElse(null);
    }

    /**
     * <!-- begin-user-doc --> <!-- end-user-doc -->
     *
     * @generated
     */
    @Override
    public Object eGet(int featureID, boolean resolve, boolean coreType) {
        switch (featureID) {
            case SysmlPackage.REQUIREMENT_VERIFICATION_MEMBERSHIP__OWNED_REQUIREMENT:
                if (resolve) {
                    return this.getOwnedRequirement();
                }
                return this.basicGetOwnedRequirement();
            case SysmlPackage.REQUIREMENT_VERIFICATION_MEMBERSHIP__VERIFIED_REQUIREMENT:
                if (resolve) {
                    return this.getVerifiedRequirement();
                }
                return this.basicGetVerifiedRequirement();
        }
        return super.eGet(featureID, resolve, coreType);
    }

    /**
     * <!-- begin-user-doc --> <!-- end-user-doc -->
     *
     * @generated
     */
    @Override
    public boolean eIsSet(int featureID) {
        switch (featureID) {
            case SysmlPackage.REQUIREMENT_VERIFICATION_MEMBERSHIP__OWNED_REQUIREMENT:
                return this.basicGetOwnedRequirement() != null;
            case SysmlPackage.REQUIREMENT_VERIFICATION_MEMBERSHIP__VERIFIED_REQUIREMENT:
                return this.basicGetVerifiedRequirement() != null;
        }
        return super.eIsSet(featureID);
    }

    /**
     * <!-- begin-user-doc --> Redefines getter generated from eAnnotation <!-- end-user-doc -->
     *
     * @generated NOT
     */
    @Override
    public ConstraintUsage getOwnedConstraint() {
        return this.getOwnedRequirement();
    }

    /**
     * <!-- begin-user-doc --> Redefines getter generated from eAnnotation <!-- end-user-doc -->
     *
     * @generated NOT
     */
    @Override
    public ConstraintUsage getReferencedConstraint() {
        return this.getVerifiedRequirement();
    }

} // RequirementVerificationMembershipImpl
