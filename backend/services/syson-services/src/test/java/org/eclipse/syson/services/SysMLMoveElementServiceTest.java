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
package org.eclipse.syson.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.emfjson.resource.JsonResourceFactoryImpl;
import org.eclipse.syson.services.api.IDefaultSysMLMoveElementService;
import org.eclipse.syson.services.api.ISysMLMoveElementCheckerService;
import org.eclipse.syson.services.api.ISysMLMoveElementServiceDelegate;
import org.eclipse.syson.services.api.MoveStatus;
import org.eclipse.syson.services.messages.DeletionMessageService;
import org.eclipse.syson.services.messages.DeletionMessageServiceConfiguration;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for the SysML move element service.
 *
 * @author gdaniel
 */
public class SysMLMoveElementServiceTest extends AbstractServiceTest {

    private ResourceSet rSet;

    private Resource resource;

    private SysMLMoveElementService moveService;

    private List<EObject> readOnlyElements;

    @BeforeEach
    public void setUp() {
        this.readOnlyElements = new ArrayList<>();
        this.moveService = new SysMLMoveElementService(List.of(), this.createDefaultMoveElementService());
        this.rSet = new ResourceSetImpl();
        // Make sure the resources we manipulate use a CrossReferenceAdapter.
        this.rSet.eAdapters().add(new ECrossReferenceAdapter());
        this.resource = new JsonResourceFactoryImpl().createResource(URI.createURI("UtilServiceTest"));
        this.rSet.getResources().add(this.resource);
    }

    @Test
    @DisplayName("GIVEN a PartUsage p1 in a Package, WHEN we move its owning membership to a PartUsage p2, THEN p2's memberships are updated and the Package doesn't contain p1 anymore")
    public void moveMembershipOfPartUsageInPackageToPartUsage() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        pack.setDeclaredName("pack");
        PartUsage p1 = SysmlFactory.eINSTANCE.createPartUsage();
        p1.setDeclaredName("p1");
        this.addInPackage(p1, pack);
        PartUsage p2 = SysmlFactory.eINSTANCE.createPartUsage();
        p2.setDeclaredName("p2");
        this.addInPackage(p2, pack);

        this.moveService.moveSemanticElement(p1, p2);

        assertThat(pack.getOwnedRelationship()).hasSize(1);
        assertThat(p2.getOwnedRelationship()).hasSize(1);
        assertThat(p2.getOwnedRelationship().get(0))
                .isInstanceOf(FeatureMembership.class)
                .returns(List.of(p1), Relationship::getOwnedRelatedElement);
    }

    @Test
    @DisplayName("GIVEN a read only element, WHEN selected as a new parent during a move action, THEN the move action should fail")
    public void forbiddenMoveToReadOnlyElement() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, pack);

        this.readOnlyElements.add(p2);

        assertFalse(this.moveService.moveSemanticElement(p1, p2).isSuccess());
    }

    @Test
    @DisplayName("GIVEN a read only element, WHEN selected as a moving object during a move action, THEN the move action should fail")
    public void forbiddenMoveOfReadOnlyElement() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, pack);

        this.readOnlyElements.add(p2);

        assertFalse(this.moveService.moveSemanticElement(p2, p1).isSuccess());
    }

    @Test
    @DisplayName("GIVEN an SysML Element, WHEN selected as a moving object during a move action to a membership, THEN the move action should fail")
    public void forbiddenMoveToMembershit() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, pack);

        this.readOnlyElements.add(p2);

        assertFalse(this.moveService.moveSemanticElement(p2, p1.getOwningMembership()).isSuccess());
    }

    @Test
    @DisplayName("Check that a elements can't be move to one of its descendant")
    public void forbiddenMoveDescendantElements() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, p1);

        assertFalse(this.moveService.moveSemanticElement(p1, p2).isSuccess());
    }

    @Test
    @DisplayName("GIVEN a typed PartUsage in a Package, WHEN we move its owning membership to a PartDefinition, THEN the PartDefinition's membership are updated, and the PartUsage's FeatureTyping is still there")
    public void moveMembershipOfTypedPartUsageInPackageToPartDefinition() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        pack.setDeclaredName("pack");
        PartUsage p1 = SysmlFactory.eINSTANCE.createPartUsage();
        p1.setDeclaredName("p1");
        this.addInPackage(p1, pack);
        PartDefinition pDef1 = SysmlFactory.eINSTANCE.createPartDefinition();
        pDef1.setDeclaredName("PDef1");
        this.addInPackage(pDef1, pack);
        FeatureTyping featureTyping = SysmlFactory.eINSTANCE.createFeatureTyping();
        p1.getOwnedRelationship().add(featureTyping);
        featureTyping.setType(pDef1);
        featureTyping.setTypedFeature(p1);
        PartDefinition pDef2 = SysmlFactory.eINSTANCE.createPartDefinition();
        pDef2.setDeclaredName("PDef2");
        this.addInPackage(pDef2, pack);

        this.moveService.moveSemanticElement(p1, pDef2);

        assertThat(pack.getOwnedRelationship()).hasSize(2);
        assertThat(pDef2.getOwnedRelationship()).hasSize(1);
        assertThat(pDef2.getOwnedRelationship().get(0))
                .isInstanceOf(FeatureMembership.class)
                .returns(List.of(p1), Relationship::getOwnedRelatedElement);
        // Make sure the FeatureTyping hasn't moved. This is typically the case if the memberships aren't created in the
        // right order, and the cross-referencer deleted references to p1.
        assertThat(p1.getOwnedRelationship()).hasSize(1);
        assertThat(p1.getOwnedRelationship().get(0)).isInstanceOf(FeatureTyping.class);
        FeatureTyping p1FeatureTyping = (FeatureTyping) p1.getOwnedRelationship().get(0);
        assertThat(p1FeatureTyping)
                .returns(pDef1, FeatureTyping::getType)
                .returns(p1, FeatureTyping::getTypedFeature);
    }

    @Test
    @DisplayName("GIVEN a delegate that can handle a move, WHEN we move an element, THEN the delegate is used")
    public void delegateMoveElement() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, pack);
        CapturingMoveElementServiceDelegate delegate = new CapturingMoveElementServiceDelegate(true, MoveStatus.buildSuccess());
        CapturingDefaultSysMLMoveElementService defaultMoveService = new CapturingDefaultSysMLMoveElementService(MoveStatus.buildFailure("Default implementation should not be used"));
        SysMLMoveElementService service = new SysMLMoveElementService(List.of(delegate), defaultMoveService);

        MoveStatus moveStatus = service.moveSemanticElement(p1, p2);

        assertThat(moveStatus.isSuccess()).isTrue();
        assertThat(delegate.moveCallCount).isEqualTo(1);
        assertThat(defaultMoveService.moveCallCount).isZero();
    }

    @Test
    @DisplayName("GIVEN no delegate that can handle a move, WHEN we move an element, THEN the default implementation is used")
    public void defaultMoveElement() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, pack);
        CapturingMoveElementServiceDelegate delegate = new CapturingMoveElementServiceDelegate(false, MoveStatus.buildFailure("Delegate should not be used"));
        CapturingDefaultSysMLMoveElementService defaultMoveService = new CapturingDefaultSysMLMoveElementService(MoveStatus.buildSuccess());
        SysMLMoveElementService service = new SysMLMoveElementService(List.of(delegate), defaultMoveService);

        MoveStatus moveStatus = service.moveSemanticElement(p1, p2);

        assertThat(moveStatus.isSuccess()).isTrue();
        assertThat(delegate.moveCallCount).isZero();
        assertThat(defaultMoveService.moveCallCount).isEqualTo(1);
    }

    @Test
    @DisplayName("GIVEN a delegate that can handle a move, WHEN the default guard would reject the move, THEN the delegate is still used")
    public void delegateIsResponsibleForMoveGuards() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, pack);
        this.readOnlyElements.add(p1);
        CapturingMoveElementServiceDelegate delegate = new CapturingMoveElementServiceDelegate(true, MoveStatus.buildSuccess());
        DefaultSysMLMoveElementService defaultMoveService = this.createDefaultMoveElementService();
        SysMLMoveElementService service = new SysMLMoveElementService(List.of(delegate), defaultMoveService);

        // The default implementation would normally reject that move but since the delegate say it can handle it, it is a success
        MoveStatus moveStatus = service.moveSemanticElement(p1, p2);

        assertThat(moveStatus.isSuccess()).isTrue();
        assertThat(delegate.canHandleCallCount).isEqualTo(1);
        assertThat(delegate.moveCallCount).isEqualTo(1);
    }

    @Test
    @DisplayName("GIVEN the default implementation, WHEN canMove rejects the move, THEN the move is not performed")
    public void defaultMoveElementUsesCanMove() {
        Package pack = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(pack);
        Package p1 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p1, pack);
        Package p2 = SysmlFactory.eINSTANCE.createPackage();
        this.addInPackage(p2, pack);
        DefaultSysMLMoveElementService defaultMoveElementService = new DefaultSysMLMoveElementService(new CapturingMoveElementCheckerService(MoveStatus.buildFailure("Forbidden")), this.createDeleteService(new IFeedbackMessageService.NoOp()));

        MoveStatus moveStatus = defaultMoveElementService.moveSemanticElement(p1, p2);

        assertThat(moveStatus.isSuccess()).isFalse();
        assertThat(pack.getOwnedRelationship()).hasSize(2);
        assertThat(p2.getOwnedRelationship()).isEmpty();
    }

    private void addInPackage(Element element, Package pack) {
        OwningMembership owningMembership = SysmlFactory.eINSTANCE.createOwningMembership();
        pack.getOwnedRelationship().add(owningMembership);
        owningMembership.getOwnedRelatedElement().add(element);
    }

    private DefaultSysMLMoveElementService createDefaultMoveElementService() {
        return new DefaultSysMLMoveElementService(new SysMLMoveElementCheckerService(e -> this.readOnlyElements.contains(e)), this.createDeleteService(new IFeedbackMessageService.NoOp()));
    }

    /**
     * Test implementation of {@link IDefaultSysMLMoveElementService} which captures calls.
     */
    private static final class CapturingDefaultSysMLMoveElementService implements IDefaultSysMLMoveElementService {

        private final MoveStatus moveStatus;

        private int moveCallCount;

        CapturingDefaultSysMLMoveElementService(MoveStatus moveStatus) {
            this.moveStatus = moveStatus;
        }

        @Override
        public MoveStatus moveSemanticElement(Element element, Element newParent) {
            this.moveCallCount++;
            return this.moveStatus;
        }
    }

    /**
     * Test implementation of {@link ISysMLMoveElementCheckerService} which returns a fixed status.
     */
    private static final class CapturingMoveElementCheckerService implements ISysMLMoveElementCheckerService {

        private final MoveStatus moveStatus;

        CapturingMoveElementCheckerService(MoveStatus moveStatus) {
            this.moveStatus = moveStatus;
        }

        @Override
        public MoveStatus canMove(Element element, Element newParent) {
            return this.moveStatus;
        }
    }

    /**
     * Test implementation of {@link ISysMLMoveElementServiceDelegate} which captures calls.
     */
    private static final class CapturingMoveElementServiceDelegate implements ISysMLMoveElementServiceDelegate {

        private final boolean canHandle;

        private final MoveStatus moveStatus;

        private int canHandleCallCount;

        private int moveCallCount;

        CapturingMoveElementServiceDelegate(boolean canHandle, MoveStatus moveStatus) {
            this.canHandle = canHandle;
            this.moveStatus = moveStatus;
        }

        @Override
        public boolean canHandle(Element element, Element newParent) {
            this.canHandleCallCount++;
            return this.canHandle;
        }

        @Override
        public MoveStatus moveSemanticElement(Element element, Element newParent) {
            this.moveCallCount++;
            return this.moveStatus;
        }
    }

    private DeleteService createDeleteService(IFeedbackMessageService feedbackService) {
        DeletionMessageServiceConfiguration configuration = new DeletionMessageServiceConfiguration();
        DeletionMessageService messages = new DeletionMessageService(configuration.createDeletionMessageSourceAccessor(new String[0], Locale.ENGLISH));
        return new DeleteService(feedbackService, messages);
    }

}
