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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EAnnotation;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.emfjson.resource.JsonResourceFactoryImpl;
import org.eclipse.syson.services.messages.DeletionMessageService;
import org.eclipse.syson.services.messages.DeletionMessageServiceConfiguration;
import org.eclipse.syson.sysml.Behavior;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.impl.PartUsageImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link DeleteService} related tests.
 *
 * @author arichard
 */
public class DeleteServiceTest {

    private static final String C = "c";

    private static final String B = "b";

    private static final String A = "a";

    private static final String MODEL = "model";

    private static final String PARENT = "parent";

    private static final String CHILD = "child";

    private DeleteService deleteService;

    private Resource resource;

    private CapturingFeedbackMessageService feedbackMessageService;

    @BeforeEach
    void beforeEach() {
        this.feedbackMessageService = new CapturingFeedbackMessageService();
        this.deleteService = new DeleteService(this.feedbackMessageService,
                new DeletionMessageService(new DeletionMessageServiceConfiguration().createDeletionMessageSourceAccessor(Locale.ENGLISH)));
        var rSet = new ResourceSetImpl();
        var ePackageRegistry = new EPackageRegistryImpl();
        ePackageRegistry.put(SysmlPackage.eNS_URI, SysmlPackage.eINSTANCE);
        rSet.setPackageRegistry(ePackageRegistry);
        this.resource = new JsonResourceFactoryImpl().createResource(URI.createURI("model.sysml"));
        rSet.getResources().add(this.resource);
        // SysON EditingContext has a ECrossReferenceAdapter
        rSet.eAdapters().add(new ECrossReferenceAdapter());
    }

    @DisplayName("GIVEN a part1 subsetting part2, WHEN part2 is deleted, then the subsetting should also be deleted.")
    @Test
    void testSusbetting() {
        var part1 = SysmlFactory.eINSTANCE.createPartUsage();
        this.resource.getContents().add(part1);
        part1.setDeclaredName("part1");
        var part2 = SysmlFactory.eINSTANCE.createPartUsage();
        this.resource.getContents().add(part2);
        part2.setDeclaredName("part2");
        var subsetting = SysmlFactory.eINSTANCE.createSubsetting();
        part1.getOwnedRelationship().add(subsetting);
        subsetting.setSubsettedFeature(part2);
        subsetting.setSubsettingFeature(part1);

        this.deleteService.deleteFromModel(part2);
        assertThat(this.resource.getContents()).hasSize(1).contains(part1);
        assertThat(part1.getOwnedRelationship()).isEmpty();
        assertThat(subsetting.eContainer()).isNull();
    }

    @DisplayName("GIVEN a part1 that has been exposed by a ViewUsage, WHEN part1 is deleted, THEN the MembershipExpose should also be deleted.")
    @Test
    void testMembershipExpose() {
        var pkg1 = SysmlFactory.eINSTANCE.createPackage();
        pkg1.setDeclaredName("Pkg1");
        this.resource.getContents().add(pkg1);

        var part1Membership = SysmlFactory.eINSTANCE.createOwningMembership();
        pkg1.getOwnedRelationship().add(part1Membership);
        var view1Membership = SysmlFactory.eINSTANCE.createOwningMembership();
        pkg1.getOwnedRelationship().add(view1Membership);

        var part1 = SysmlFactory.eINSTANCE.createPartUsage();
        part1.setDeclaredName("part1");
        part1Membership.getOwnedRelatedElement().add(part1);

        var view1 = SysmlFactory.eINSTANCE.createViewUsage();
        view1.setDeclaredName("view1");
        view1Membership.getOwnedRelatedElement().add(view1);

        var membershipExpose = SysmlFactory.eINSTANCE.createMembershipExpose();
        view1.getOwnedRelationship().add(membershipExpose);
        membershipExpose.setImportedMembership(part1Membership);

        assertThat(this.resource.getContents()).hasSize(1).contains(pkg1);
        assertThat(pkg1.getMember()).hasSize(2);
        assertThat(view1.getExposedElement()).isNotEmpty();

        this.deleteService.deleteFromModel(part1);
        assertThat(pkg1.getMember()).hasSize(1).contains(view1);
        assertThat(view1.getExposedElement()).isEmpty();

    }

    @DisplayName("GIVEN a SysML element with and EMF EAnnotation, WHEN it is deleted, THEN the deletion completes without error")
    @Test
    void testDeleteSysMLElementWithEAnnotation() {
        var pkg1 = SysmlFactory.eINSTANCE.createPackage();
        pkg1.setDeclaredName("Pkg1");
        this.resource.getContents().add(pkg1);

        EAnnotation annotation = EcoreFactory.eINSTANCE.createEAnnotation();
        pkg1.getEAnnotations().add(annotation);

        assertThat(this.resource.getContents()).hasSize(1).contains(pkg1);
        this.deleteService.deleteFromModel(pkg1);
        assertThat(this.resource.getContents()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an element already moved to another membership, WHEN deleting its old empty membership, THEN the moved element and its dependents survive")
    void deleteOldMembershipAfterMove() {
        // GIVEN this programmatic abstract containment after moving an anonymous feature:
        // Package parent
        //     OwningMembership oldMembership (empty)
        //     OwningMembership newMembership
        //         Feature moved
        // Root Feature dependent explicitly redefines moved.
        Package parent = SysmlFactory.eINSTANCE.createPackage();
        this.resource.getContents().add(parent);
        Feature moved = SysmlFactory.eINSTANCE.createPartUsage();
        this.addMember(parent, moved);
        Element oldMembership = (Element) moved.eContainer();
        this.addMember(parent, moved);
        Feature dependent = this.addRootFeature();
        this.redefine(dependent, moved);

        // WHEN deleting only the old empty membership.
        this.deleteService.deleteFromModel(oldMembership);

        // THEN the moved feature and its incoming redefinition survive unchanged.
        assertThat(parent.getOwnedMember()).containsExactly(moved);
        assertThat(dependent.getOwnedRedefinition()).extracting(redefinition -> redefinition.getRedefinedFeature()).containsExactly(moved);
    }

    @Test
    @DisplayName("GIVEN C redefining B redefining A, WHEN deleting A, THEN the dependent features and their memberships are deleted transitively")
    void deleteRootFeatureAndItsDependentRedefinitions() {
        // GIVEN this SysML model:
        // package model {
        //     part parent {
        //         part a;
        //     }
        //     part child :> parent {
        //         part b redefines a;
        //     }
        //     part grandchild :> child {
        //         part c redefines b;
        //     }
        // }
        Package model = this.addPackage(MODEL);
        Feature parent = this.addPart(model, PARENT);
        Feature a = this.addPart(parent, A);
        Feature child = this.addPart(model, CHILD);
        this.addSubsetting(child, parent);
        Feature b = this.addPart(child, B);
        Feature grandchild = this.addPart(model, "grandchild");
        this.addSubsetting(grandchild, child);
        Feature c = this.addPart(grandchild, C);
        this.redefine(b, a);
        this.redefine(c, b);
        Element bMembership = b.getOwningMembership();
        Element cMembership = c.getOwningMembership();

        // WHEN deleting the root feature a.
        assertThat(this.deleteService.deleteFromModel(a)).isSameAs(a);

        // THEN the whole feature chain and its memberships are removed from the surviving owners.
        assertThat(model.getOwnedMember()).containsExactly(parent, child, grandchild);
        assertThat(parent.getOwnedFeature()).isEmpty();
        assertThat(child.getOwnedFeature()).isEmpty();
        assertThat(grandchild.getOwnedFeature()).isEmpty();
        assertThat(bMembership.eContainer()).isNull();
        assertThat(cMembership.eContainer()).isNull();
        assertThat(this.resource.getContents()).containsExactly(model);
    }

    @Test
    @DisplayName("GIVEN C redefining B redefining A, WHEN deleting B, THEN C redefines A through its existing relationship and retains its local configuration")
    void redirectIncomingRedefinitionToSurvivingTarget() {
        // GIVEN this SysML model:
        // package model {
        //     part a;
        //     part b redefines a;
        //     part <configured> c redefines b {
        //         part nested;
        //     }
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        c.setDeclaredShortName("configured");
        Feature nested = this.addPart(c, "nested");
        this.redefine(b, a);
        this.redefine(c, b);
        Redefinition incoming = c.getOwnedRedefinition().getFirst();
        Element membership = c.getOwningMembership();

        // WHEN removing the intermediate redefinition b.
        this.deleteService.deleteFromModel(b);

        // THEN c keeps its identity, membership, content and relationship, now pointing to a.
        assertThat(model.getOwnedMember()).containsExactly(a, c);
        assertThat(c.getOwningMembership()).isSameAs(membership);
        assertThat(c.getDeclaredName()).isEqualTo(C);
        assertThat(c.getDeclaredShortName()).isEqualTo("configured");
        assertThat(c.getOwnedMember()).containsExactly(nested);
        assertThat(c.getOwnedRedefinition()).containsExactly(incoming);
        assertThat(incoming.getRedefinedFeature()).isSameAs(a);
    }

    @Test
    @DisplayName("GIVEN C redefining B redefining A, WHEN deleting C, THEN the surviving chain is unchanged")
    void deleteLeafRedefinitionOnly() {
        // GIVEN this SysML model:
        // package model {
        //     part a;
        //     part b redefines a;
        //     part c redefines b;
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        this.redefine(b, a);
        this.redefine(c, b);
        Redefinition surviving = b.getOwnedRedefinition().getFirst();

        // WHEN deleting the last redefinition c.
        this.deleteService.deleteFromModel(c);

        // THEN a and b retain their relationship.
        assertThat(model.getOwnedMember()).containsExactly(a, b);
        assertThat(b.getOwnedRedefinition()).containsExactly(surviving);
        assertThat(surviving.getRedefinedFeature()).isSameAs(a);
    }

    @Test
    @DisplayName("GIVEN several incoming redefinitions across documents, WHEN deleting their common intermediate, THEN all existing relationships are redirected")
    void redirectSeveralDependentsAcrossDocuments() {
        // GIVEN model.sysml:
        // package model {
        //     part a;
        //     part b redefines a;
        //     part c redefines b;
        // }
        // other.sysml:
        // package other {
        //     part d redefines model::b;
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        Package other = this.addPackage("other");
        Resource otherResource = new JsonResourceFactoryImpl().createResource(URI.createURI("other.sysml"));
        this.resource.getResourceSet().getResources().add(otherResource);
        otherResource.getContents().add(other);
        Feature d = this.addPart(other, "d");
        this.redefine(b, a);
        this.redefine(c, b);
        this.redefine(d, b);
        Redefinition first = c.getOwnedRedefinition().getFirst();
        Redefinition second = d.getOwnedRedefinition().getFirst();

        // WHEN deleting their common intermediate b.
        this.deleteService.deleteFromModel(b);

        // THEN both relationships survive with a as their target, in their original documents.
        assertThat(c.getOwnedRedefinition()).containsExactly(first);
        assertThat(d.getOwnedRedefinition()).containsExactly(second);
        assertThat(first.getRedefinedFeature()).isSameAs(a);
        assertThat(second.getRedefinedFeature()).isSameAs(a);
        assertThat(model.getOwnedMember()).containsExactly(a, c);
        assertThat(other.getOwnedMember()).containsExactly(d);
        assertThat(d.eResource()).isSameAs(otherResource);
    }

    @Test
    @DisplayName("GIVEN two independent same-name chains, WHEN deleting one root, THEN only its actual dependents are removed")
    void preserveUnrelatedHomonymousFeatures() {
        // GIVEN this SysML model:
        // package first {
        //     part parent {
        //         part a;
        //     }
        //     part child :> parent {
        //         part b redefines a;
        //     }
        // }
        // package second {
        //     part parent {
        //         part a;
        //     }
        //     part child :> parent {
        //         part b redefines a;
        //     }
        // }
        Package first = this.addPackage("first");
        Feature firstParent = this.addPart(first, PARENT);
        Feature firstA = this.addPart(firstParent, A);
        Feature firstChild = this.addPart(first, CHILD);
        this.addSubsetting(firstChild, firstParent);
        Feature firstB = this.addPart(firstChild, B);
        this.redefine(firstB, firstA);
        Package second = this.addPackage("second");
        Feature secondParent = this.addPart(second, PARENT);
        Feature secondA = this.addPart(secondParent, A);
        Feature secondChild = this.addPart(second, CHILD);
        this.addSubsetting(secondChild, secondParent);
        Feature secondB = this.addPart(secondChild, B);
        this.redefine(secondB, secondA);
        Redefinition untouched = secondB.getOwnedRedefinition().getFirst();

        // WHEN deleting first::parent::a.
        this.deleteService.deleteFromModel(firstA);

        // THEN object identity determines the cascade, independently of names.
        assertThat(firstParent.getOwnedFeature()).isEmpty();
        assertThat(firstChild.getOwnedFeature()).isEmpty();
        assertThat(secondParent.getOwnedFeature()).containsExactly(secondA);
        assertThat(secondChild.getOwnedFeature()).containsExactly(secondB);
        assertThat(secondB.getOwnedRedefinition()).containsExactly(untouched);
        assertThat(untouched.getRedefinedFeature()).isSameAs(secondA);
    }

    @Test
    @DisplayName("GIVEN a feature redefining several targets, WHEN deleting it, THEN incoming links are cleaned without choosing a replacement")
    void cleanMultipleRedefinitionsWithoutRepair() {
        // GIVEN this SysML model:
        // package model {
        //     part a;
        //     part other;
        //     part b redefines a, other;
        //     part c redefines b;
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature other = this.addPart(model, "other");
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        this.redefine(b, a);
        this.redefine(b, other);
        this.redefine(c, b);

        // WHEN deleting b, whose two explicit redefinitions make redirection ambiguous.
        this.deleteService.deleteFromModel(b);

        // THEN c survives without a redefinition, while both possible targets remain unchanged.
        assertThat(model.getOwnedMember()).containsExactly(a, other, c);
        assertThat(c.getOwnedRelationship()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a dependent already redefining the replacement target, WHEN deleting an intermediate feature, THEN its existing mapping survives without a duplicate")
    void preserveExistingRedefinitionToReplacementTarget() {
        // GIVEN this SysML model, where c already has a direct mapping to a as well as a mapping through b.
        // package model {
        //     part a;
        //     part b redefines a;
        //     part c redefines b, a;
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        this.redefine(b, a);
        this.redefine(c, b);
        Redefinition obsoleteLink = c.getOwnedRedefinition().getFirst();
        this.redefine(c, a);
        Redefinition retainedLink = c.getOwnedRedefinition().getLast();

        // WHEN b is removed, redirecting its incoming link to a would duplicate c's existing mapping.
        this.deleteService.deleteFromModel(b);

        // THEN the existing c-to-a relationship keeps its identity and the obsolete c-to-b link is detached.
        assertThat(model.getOwnedMember()).containsExactly(a, c);
        assertThat(c.getOwnedRedefinition()).containsExactly(retainedLink);
        assertThat(retainedLink.getRedefinedFeature()).isSameAs(a);
        assertThat(obsoleteLink.eContainer()).isNull();
        assertThat(this.feedbackMessageService.getFeedbackMessages()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a redirected link between nested memberships, WHEN inference fails during cleanup, THEN its identity, order and inverse references are restored")
    void restoreRedirectedLinkWhenInferenceFails() {
        // GIVEN this SysML model:
        // package model {
        //     part a;
        //     part b redefines a;
        //     part c redefines b {
        //         part before;
        //         part after;
        //     }
        // }
        // The stored relationship order is before's membership, c-to-b, after's membership.
        // A test implementation overrides inference to induce failure after temporary detachment;
        // the real EMF containment and cross-reference notifications remain active.
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Runnable failInference = mock(Runnable.class);
        Feature c = new PartUsageImpl() {
            @Override
            public org.eclipse.emf.common.util.EList<Specialization> getOwnedSpecialization() {
                if (this.getOwnedRelationship().stream().noneMatch(Redefinition.class::isInstance)) {
                    failInference.run();
                }
                return super.getOwnedSpecialization();
            }
        };
        c.setDeclaredName(C);
        this.addMember(model, c);
        this.redefine(b, a);
        this.addPart(c, "before");
        this.redefine(c, b);
        Redefinition link = c.getOwnedRedefinition().getFirst();
        this.addPart(c, "after");
        List<Relationship> originalOrder = List.copyOf(c.getOwnedRelationship());
        ECrossReferenceAdapter adapter = ECrossReferenceAdapter.getCrossReferenceAdapter(a);
        doThrow(new IllegalStateException("inference failed")).when(failInference).run();

        // WHEN cleanup evaluates c without its redirected link, the induced inference error is propagated.
        assertThatThrownBy(() -> this.deleteService.deleteFromModel(b)).isInstanceOf(IllegalStateException.class).hasMessage("inference failed");

        // THEN the completed redirection remains, and cleanup restores the same link at its original index.
        assertThat(b.eResource()).isNull();
        assertThat(c.getOwnedRelationship()).containsExactlyElementsOf(originalOrder);
        assertThat(link.eContainer()).isSameAs(c);
        assertThat(link.getRedefinedFeature()).isSameAs(a);
        assertThat(adapter.getInverseReferences(a)).anySatisfy(setting -> assertThat(setting.getEObject()).isSameAs(link));
    }

    @Test
    @DisplayName("GIVEN a converging redefinition graph, WHEN deleting its root, THEN every dependent is removed once")
    void cascadeThroughConvergingRedefinitions() {
        // GIVEN this SysML model:
        // package model {
        //     part parent {
        //         part a;
        //     }
        //     part left :> parent {
        //         part b redefines a;
        //     }
        //     part right :> parent {
        //         part c redefines a;
        //     }
        //     part leaf :> left, right {
        //         part d redefines b, c;
        //     }
        // }
        Package model = this.addPackage(MODEL);
        Feature parent = this.addPart(model, PARENT);
        Feature a = this.addPart(parent, A);
        Feature left = this.addPart(model, "left");
        this.addSubsetting(left, parent);
        Feature b = this.addPart(left, B);
        Feature right = this.addPart(model, "right");
        this.addSubsetting(right, parent);
        Feature c = this.addPart(right, C);
        Feature leaf = this.addPart(model, "leaf");
        this.addSubsetting(leaf, left);
        this.addSubsetting(leaf, right);
        Feature d = this.addPart(leaf, "d");
        this.redefine(b, a);
        this.redefine(c, a);
        this.redefine(d, b);
        this.redefine(d, c);

        // WHEN deleting a, the cascade reaches d through both paths despite d's multiple targets.
        this.deleteService.deleteFromModel(a);

        // THEN no dependent feature or membership remains.
        assertThat(model.getOwnedMember()).containsExactly(parent, left, right, leaf);
        assertThat(parent.getOwnedFeature()).isEmpty();
        assertThat(left.getOwnedFeature()).isEmpty();
        assertThat(right.getOwnedFeature()).isEmpty();
        assertThat(leaf.getOwnedFeature()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a cycle fully contained in a deleted package, WHEN deleting that package, THEN the cycle is removed and surviving dependents receive normal reference cleanup")
    void deleteContainerWithContainedCycle() {
        // GIVEN this intentionally cyclic SysML model:
        // package model {
        //     package removed {
        //         part a redefines b;
        //         part b redefines a;
        //     }
        //     part c redefines removed::a;
        // }
        Package model = this.addPackage(MODEL);
        Package removed = SysmlFactory.eINSTANCE.createPackage();
        removed.setDeclaredName("removed");
        this.addMember(model, removed);
        Feature a = this.addPart(removed, A);
        Feature b = this.addPart(removed, B);
        Feature c = this.addPart(model, C);
        this.redefine(a, b);
        this.redefine(b, a);
        this.redefine(c, a);

        // WHEN removing the complete cycle, c survives outside the selected package.
        this.deleteService.deleteFromModel(removed);

        // THEN the package and both cyclic features are gone; c loses its obsolete link without cancellation.
        assertThat(model.getOwnedMember()).containsExactly(c);
        assertThat(removed.eResource()).isNull();
        assertThat(a.eResource()).isNull();
        assertThat(b.eResource()).isNull();
        assertThat(c.getOwnedRelationship()).isEmpty();
        assertThat(this.feedbackMessageService.getFeedbackMessages()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a cycle completed by a later deletion cascade, WHEN the final scope is computed, THEN the entire cycle is deleted without cancellation")
    void allowCycleFullyCoveredByFinalCascadeScope() {
        // GIVEN this intentionally cyclic SysML model:
        // package model {
        //     part removed {
        //         part a redefines model::dependent::b;
        //         part trigger;
        //     }
        //     part dependent :> removed {
        //         part b redefines removed::trigger, removed::a;
        //     }
        // }
        Package model = this.addPackage(MODEL);
        Feature removed = this.addPart(model, "removed");
        Feature a = this.addPart(removed, A);
        Feature trigger = this.addPart(removed, "trigger");
        Feature dependent = this.addPart(model, "dependent");
        this.addSubsetting(dependent, removed);
        Feature b = this.addPart(dependent, B);
        this.redefine(a, b);
        this.redefine(b, trigger);
        this.redefine(b, a);

        // WHEN a is collected before trigger, b is outside the initial scope but the trigger cascade adds it later.
        this.deleteService.deleteFromModel(removed);

        // THEN the final scope contains the whole a -> b -> a cycle, while dependent itself survives.
        assertThat(model.getOwnedMember()).containsExactly(dependent);
        assertThat(dependent.getOwnedFeature()).isEmpty();
        assertThat(a.eResource()).isNull();
        assertThat(b.eResource()).isNull();
        assertThat(trigger.eResource()).isNull();
        assertThat(this.feedbackMessageService.getFeedbackMessages()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a cyclic redefinition chain, WHEN deleting one feature, THEN the entire deletion is cancelled and feedback identifies the cycle")
    void cancelDeletionWithCyclicRedefinitions() {
        // GIVEN this intentionally invalid cyclic SysML model:
        // package model {
        //     part a redefines b;
        //     part b redefines a;
        //     part c redefines b;
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        this.redefine(a, b);
        this.redefine(b, a);
        this.redefine(c, b);
        Redefinition aToB = a.getOwnedRedefinition().getFirst();
        Redefinition bToA = b.getOwnedRedefinition().getFirst();
        Redefinition cToB = c.getOwnedRedefinition().getFirst();

        // WHEN deleting b from the cycle.
        this.deleteService.deleteFromModel(b);

        // THEN all elements and original relationship instances are preserved; the message closes the actual cycle.
        assertThat(model.getOwnedMember()).containsExactly(a, b, c);
        assertThat(a.getOwnedRedefinition()).containsExactly(aToB);
        assertThat(b.getOwnedRedefinition()).containsExactly(bToA);
        assertThat(c.getOwnedRedefinition()).containsExactly(cToB);
        assertThat(aToB.getRedefinedFeature()).isSameAs(b);
        assertThat(bToA.getRedefinedFeature()).isSameAs(a);
        assertThat(cToB.getRedefinedFeature()).isSameAs(b);
        assertThat(this.feedbackMessageService.getFeedbackMessages()).singleElement().satisfies(message -> {
            assertThat(message.level()).isEqualTo(MessageLevel.WARNING);
            assertThat(message.body()).contains("Deletion of 'model.sysml/model::b' was cancelled",
                    "model.sysml/model::a -> model.sysml/model::b -> model.sysml/model::a", "No model elements were deleted");
        });
    }

    @Test
    @DisplayName("GIVEN a surviving target in an existing cycle, WHEN deleting an intermediate feature, THEN its incoming link is redirected and the cycle is preserved")
    void redirectToSurvivingTargetInExistingCycle() {
        // GIVEN this SysML model with a semantically invalid cycle between a and d:
        // package model {
        //     part a redefines d;
        //     part b redefines a;
        //     part c redefines b;
        //     part d redefines a;
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        Feature d = this.addPart(model, "d");
        this.redefine(a, d);
        this.redefine(b, a);
        this.redefine(c, b);
        this.redefine(d, a);
        Redefinition incoming = c.getOwnedRedefinition().getFirst();

        // WHEN deleting b, which is outside the cycle.
        this.deleteService.deleteFromModel(b);

        // THEN c's existing relationship now targets a, and the links between a and d are preserved.
        assertThat(model.getOwnedMember()).containsExactly(a, c, d);
        assertThat(c.getOwnedRedefinition()).containsExactly(incoming);
        assertThat(incoming.getRedefinedFeature()).isSameAs(a);
        assertThat(a.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(d);
        assertThat(d.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(a);
    }

    @Test
    @DisplayName("GIVEN a cycle through a feature with several targets, WHEN deleting an intermediate feature, THEN deletion is cancelled and all targets remain")
    void cancelDeletionWithCycleThroughMultipleTargets() {
        // GIVEN this intentionally invalid cyclic SysML model:
        // package model {
        //     part a redefines b, d;
        //     part b redefines a;
        //     part c redefines b;
        //     part d;
        // }
        Package model = this.addPackage(MODEL);
        Feature a = this.addPart(model, A);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        Feature d = this.addPart(model, "d");
        this.redefine(a, b);
        this.redefine(a, d);
        this.redefine(b, a);
        this.redefine(c, b);

        // WHEN deleting b, its single target a still participates in a redefinition cycle with b.
        this.deleteService.deleteFromModel(b);

        // THEN cancellation preserves b, c's original mapping and both of a's targets, including the unrelated d.
        assertThat(model.getOwnedMember()).containsExactly(a, b, c, d);
        assertThat(c.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(b);
        assertThat(a.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(b, d);
        assertThat(b.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(a);
        assertThat(this.feedbackMessageService.getFeedbackMessages()).singleElement().satisfies(message -> {
            assertThat(message.body()).contains("model.sysml/model::a -> model.sysml/model::b -> model.sysml/model::a");
        });
    }

    @Test
    @DisplayName("GIVEN an anonymous feature in a redefinition cycle, WHEN deleting its partner, THEN feedback identifies the document, owner and anonymous sibling position")
    void identifyAnonymousCycleParticipant() {
        // GIVEN this SysML model:
        // package model {
        //     part spare;
        //     part anonymous redefines b;
        //     part b redefines anonymous;
        // }
        // Clear anonymous's declared name programmatically; b still references the same second PartUsage.
        Package model = this.addPackage(MODEL);
        this.addPart(model, "spare");
        Feature anonymous = this.addPart(model, "anonymous");
        Feature b = this.addPart(model, B);
        this.redefine(anonymous, b);
        this.redefine(b, anonymous);
        anonymous.setDeclaredName(null);

        // WHEN deleting b, the cycle must be reported without inferring names through that cycle.
        this.deleteService.deleteFromModel(b);

        // THEN deletion is cancelled and the message locates the unnamed feature unambiguously.
        assertThat(model.getOwnedMember()).hasSize(3);
        assertThat(b.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(anonymous);
        assertThat(anonymous.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(b);
        assertThat(this.feedbackMessageService.getFeedbackMessages()).singleElement().satisfies(message -> {
            assertThat(message.body()).contains("model.sysml/model::<PartUsage#2> -> model.sysml/model::b -> model.sysml/model::<PartUsage#2>");
        });
    }

    @Test
    @DisplayName("GIVEN a null redefinition target, WHEN deleting its feature, THEN incoming redefinitions are cleaned without cascading")
    void cleanMissingRedefinitionTargetWithoutRepair() {
        // GIVEN this incomplete EMF variant of the SysML declarations:
        // package model {
        //     part b;
        //     part c redefines b;
        // }
        // EMF additionally attaches to b a Redefinition with a null redefinedFeature.
        Package model = this.addPackage(MODEL);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        this.redefine(b, null);
        this.redefine(c, b);

        // WHEN deleting b, the incomplete explicit relationship prevents treating it as a root.
        this.deleteService.deleteFromModel(b);

        // THEN c survives without its incoming relationship; no replacement is invented.
        assertThat(model.getOwnedMember()).containsExactly(c);
        assertThat(c.getOwnedRelationship()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a deleted intermediate with an unresolved proxy target, WHEN deletion is planned, THEN the dependent survives and its dangling relationship is removed")
    void cleanUnresolvedRedefinitionTargetWithoutRepair() {
        // GIVEN this abstract SysML fixture:
        // package model {
        //     part b;
        //     part c redefines b;
        // }
        // EMF adds b's redefinition with an unresolved proxy at missing.sysml#original.
        Package model = this.addPackage(MODEL);
        Feature b = this.addPart(model, B);
        Feature c = this.addPart(model, C);
        Feature proxy = SysmlFactory.eINSTANCE.createPartUsage();
        ((InternalEObject) proxy).eSetProxyURI(URI.createURI("missing.sysml#original"));
        this.redefine(b, proxy);
        this.redefine(c, b);

        // WHEN removing the intermediate feature b.
        this.deleteService.deleteFromModel(b);

        // THEN c is preserved and its relationship is cleaned without assigning the proxy as a new target.
        assertThat(model.getOwnedMember()).containsExactly(c);
        assertThat(c.getOwnedRedefinition()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a root parameter with an explicit redefining parameter, WHEN deleting the root, THEN its dependent is also deleted")
    void cascadeFromRootParameter() {
        // GIVEN this KerML model:
        // behavior parent {
        //     in feature source;
        // }
        // behavior child :> parent {
        //     in feature local redefines parent::source;
        // }
        Behavior parent = SysmlFactory.eINSTANCE.createBehavior();
        parent.setDeclaredName("parent");
        Behavior child = SysmlFactory.eINSTANCE.createBehavior();
        child.setDeclaredName("child");
        this.resource.getContents().add(parent);
        this.resource.getContents().add(child);
        Feature source = SysmlFactory.eINSTANCE.createFeature();
        source.setDeclaredName("source");
        source.setDirection(FeatureDirectionKind.IN);
        FeatureMembership sourceMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        parent.getOwnedRelationship().add(sourceMembership);
        sourceMembership.getOwnedRelatedElement().add(source);
        Feature local = SysmlFactory.eINSTANCE.createFeature();
        local.setDeclaredName("local");
        local.setDirection(FeatureDirectionKind.IN);
        FeatureMembership localMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        child.getOwnedRelationship().add(localMembership);
        localMembership.getOwnedRelatedElement().add(local);
        Specialization specialization = SysmlFactory.eINSTANCE.createSpecialization();
        specialization.setSpecific(child);
        specialization.setGeneral(parent);
        child.getOwnedRelationship().add(specialization);
        this.redefine(local, source);

        // WHEN deleting the original parameter from parent.
        this.deleteService.deleteFromModel(source);

        // THEN the dependent loses its slot together with its original parameter.
        assertThat(parent.getOwnedFeature()).isEmpty();
        assertThat(child.getOwnedFeature()).isEmpty();
        assertThat(local.eResource()).isNull();
    }

    @Test
    @DisplayName("GIVEN internal and external redefinitions, WHEN their owner's subtree is deleted, THEN internal features are deleted and only surviving relationships are redirected")
    void preserveDeletionScopeWhenRedirectingExternalRedefinitions() {
        // GIVEN this SysML model:
        // package kept {
        //     part a;
        //     part outside redefines discarded::b;
        //     part last redefines discarded::b::inside;
        // }
        // package discarded {
        //     part b redefines kept::a {
        //         part inside redefines discarded::b;
        //     }
        // }
        Package kept = this.addPackage("kept");
        Feature a = this.addPart(kept, A);
        Package discarded = this.addPackage("discarded");
        Feature b = this.addPart(discarded, B);
        Feature inside = this.addPart(b, "inside");
        Feature outside = this.addPart(kept, "outside");
        Feature last = this.addPart(kept, "last");
        this.redefine(b, a);
        this.redefine(inside, b);
        this.redefine(outside, b);
        this.redefine(last, inside);
        Redefinition internalRelationship = inside.getOwnedRedefinition().getFirst();
        Redefinition externalRelationship = outside.getOwnedRedefinition().getFirst();
        Redefinition lastRelationship = last.getOwnedRedefinition().getFirst();

        // WHEN deleting the entire discarded package, including b and inside.
        this.deleteService.deleteFromModel(discarded);

        // THEN containment takes priority: inside is deleted without retargeting its own relationship.
        assertThat(this.resource.getContents()).containsExactly(kept);
        assertThat(b.eResource()).isNull();
        assertThat(inside.eResource()).isNull();
        assertThat(internalRelationship.getRedefinedFeature()).isSameAs(b);
        // External relationships survive and skip both removed intermediates where needed.
        assertThat(outside.getOwnedRedefinition()).containsExactly(externalRelationship);
        assertThat(last.getOwnedRedefinition()).containsExactly(lastRelationship);
        assertThat(externalRelationship.getRedefinedFeature()).isSameAs(a);
        assertThat(lastRelationship.getRedefinedFeature()).isSameAs(a);
        assertThat(kept.getOwnedMember()).containsExactly(a, outside, last);
    }

    @Test
    @DisplayName("GIVEN package-level redefinitions, WHEN their original package is deleted, THEN the redefining features are deleted transitively")
    void deletePackageLevelRedefiningFeatures() {
        // GIVEN this representation of an existing model with package-level links constructed through EMF:
        // package discarded {
        //     part a;
        // }
        // package kept {
        //     part b redefines discarded::a;
        //     part c redefines b;
        // }
        Package discarded = this.addPackage("discarded");
        Feature a = this.addPart(discarded, A);
        Package kept = this.addPackage("kept");
        Feature b = this.addPart(kept, B);
        Feature c = this.addPart(kept, C);
        this.redefine(b, a);
        this.redefine(c, b);
        Element bMembership = b.getOwningMembership();
        Element cMembership = c.getOwningMembership();

        // WHEN the root feature is removed through its containing package.
        this.deleteService.deleteFromModel(discarded);

        // THEN b and c and their memberships are removed from the surviving package.
        assertThat(this.resource.getContents()).containsExactly(kept);
        assertThat(kept.getOwnedMember()).isEmpty();
        assertThat(bMembership.eContainer()).isNull();
        assertThat(cMembership.eContainer()).isNull();
    }

    @Test
    @DisplayName("GIVEN an existing redefinition between sibling contexts, WHEN its chain root is deleted, THEN the cascade crosses the link")
    void cascadeThroughExistingSiblingRedefinition() {
        // GIVEN this SysML model with a synthetic c-to-b redefinition between sibling contexts:
        // package model {
        //     part parent {
        //         part a;
        //     }
        //     part child :> parent {
        //         part b redefines a;
        //     }
        //     part sibling :> parent {
        //         part c redefines child::b;
        //     }
        //     part leaf :> sibling {
        //         part d redefines c;
        //     }
        // }
        Package model = this.addPackage(MODEL);
        Feature parent = this.addPart(model, PARENT);
        Feature a = this.addPart(parent, A);
        Feature child = this.addPart(model, CHILD);
        this.addSubsetting(child, parent);
        Feature b = this.addPart(child, B);
        this.redefine(b, a);
        Feature sibling = this.addPart(model, "sibling");
        this.addSubsetting(sibling, parent);
        Feature c = this.addPart(sibling, C);
        this.redefine(c, b);
        Feature leaf = this.addPart(model, "leaf");
        this.addSubsetting(leaf, sibling);
        Feature d = this.addPart(leaf, "d");
        this.redefine(d, c);

        // WHEN deleting a, b is reached by the cascade before the dependency crosses to sibling.
        this.deleteService.deleteFromModel(a);

        // THEN b, c and d are deleted through the recorded links, and their owners stay in the model.
        assertThat(model.getOwnedMember()).containsExactly(parent, child, sibling, leaf);
        assertThat(child.getOwnedFeature()).isEmpty();
        assertThat(sibling.getOwnedFeature()).isEmpty();
        assertThat(leaf.getOwnedFeature()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a dependent feature with nested content, WHEN a cascade removes it, THEN redefinitions of its newly removed content are also analyzed")
    void analyzeContentsOfFeaturesAddedToCascade() {
        // GIVEN this SysML model:
        // package model {
        //     part parent {
        //         part a;
        //     }
        //     part child :> parent {
        //         part b redefines a {
        //             part nested;
        //         }
        //     }
        //     part grandchild :> child {
        //         part nestedOwner :> child::b {
        //             part c redefines child::b::nested;
        //         }
        //     }
        // }
        Package model = this.addPackage(MODEL);
        Feature parent = this.addPart(model, PARENT);
        Feature a = this.addPart(parent, A);
        Feature child = this.addPart(model, CHILD);
        this.addSubsetting(child, parent);
        Feature b = this.addPart(child, B);
        Feature nested = this.addPart(b, "nested");
        Feature grandchild = this.addPart(model, "grandchild");
        this.addSubsetting(grandchild, child);
        Feature nestedOwner = this.addPart(grandchild, "nestedOwner");
        this.addSubsetting(nestedOwner, b);
        Feature c = this.addPart(nestedOwner, C);
        this.redefine(b, a);
        this.redefine(c, nested);

        // WHEN deleting a, b and its nested feature enter the deletion scope.
        this.deleteService.deleteFromModel(a);

        // THEN the newly removed nested root also triggers deletion of c and its membership.
        assertThat(parent.getOwnedFeature()).isEmpty();
        assertThat(child.getOwnedFeature()).isEmpty();
        assertThat(grandchild.getOwnedFeature()).containsExactly(nestedOwner);
        assertThat(nestedOwner.getOwnedFeature()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a redirection target later removed by another cascade, WHEN deletion is planned, THEN the incoming relationship targets the final surviving ancestor")
    void redirectUsingFinalDeletionScope() {
        // GIVEN this SysML model; b is declared before the feature that triggers the second cascade:
        // package model {
        //     part z;
        //     part removed {
        //         part b redefines model::specialized::holder::a;
        //         part x;
        //     }
        //     part specialized :> removed {
        //         part holder redefines removed::x {
        //             part a redefines model::z;
        //         }
        //     }
        //     part c redefines removed::b;
        // }
        // The b-to-a and c-to-b links across unrelated contexts are synthetic EMF fixture links.
        // The x-to-holder cascade, however, follows real inheritance through specialized.
        Package model = this.addPackage(MODEL);
        Feature z = this.addPart(model, "z");
        Feature removed = this.addPart(model, "removed");
        Feature b = this.addPart(removed, B);
        Feature x = this.addPart(removed, "x");
        Feature specialized = this.addPart(model, "specialized");
        this.addSubsetting(specialized, removed);
        Feature holder = this.addPart(specialized, "holder");
        Feature a = this.addPart(holder, A);
        Feature c = this.addPart(model, C);
        this.redefine(b, a);
        this.redefine(holder, x);
        this.redefine(a, z);
        this.redefine(c, b);
        Redefinition relationship = c.getOwnedRedefinition().getFirst();

        // WHEN removing the container, x's cascade removes holder and therefore also a.
        this.deleteService.deleteFromModel(removed);

        // THEN c skips b and a and targets z, independently of the discovery order.
        assertThat(model.getOwnedMember()).containsExactly(z, specialized, c);
        assertThat(specialized.getOwnedFeature()).isEmpty();
        assertThat(c.getOwnedRedefinition()).containsExactly(relationship);
        assertThat(relationship.getRedefinedFeature()).isSameAs(z);
        assertThat(holder.eResource()).isNull();
    }

    @Test
    @DisplayName("GIVEN nested subsettings, WHEN their target subtree is deleted, THEN both relationships are removed while their owning features survive")
    void cleanSubsettingsTargetingNestedFeatures() {
        // GIVEN this SysML model:
        // package package1 {
        //     part p1 {
        //         part p11;
        //     }
        //     part p2 :> p1 {
        //         part p22 :> p11;
        //     }
        // }
        Package model = this.addPackage("package1");
        Feature p1 = this.addPart(model, "p1");
        Feature p11 = this.addPart(p1, "p11");
        Feature p2 = this.addPart(model, "p2");
        Feature p22 = this.addPart(p2, "p22");
        Subsetting first = this.addSubsetting(p2, p1);
        Subsetting nested = this.addSubsetting(p22, p11);

        // WHEN deleting p1 and its nested feature p11.
        this.deleteService.deleteFromModel(p1);

        // THEN subsetting cleanup deletes relationships, not their source features.
        assertThat(model.getOwnedMember()).containsExactly(p2);
        assertThat(p2.getOwnedFeature()).containsExactly(p22);
        assertThat(p2.getOwnedRelationship()).doesNotContain(first);
        assertThat(p22.getOwnedRelationship()).isEmpty();
        assertThat(first.eContainer()).isNull();
        assertThat(nested.eContainer()).isNull();
    }

    /**
     * Adds this SysML declaration to model.sysml:
     * <pre>
     * package $name {}
     * </pre>
     *
     * @param name
     *            the declared package name represented by $name
     * @return the new package
     */
    private Package addPackage(String name) {
        Package model = SysmlFactory.eINSTANCE.createPackage();
        model.setDeclaredName(name);
        this.resource.getContents().add(model);
        return model;
    }

    /**
     * Adds this SysML declaration inside an existing $owner:
     * <pre>
     * part $name;
     * </pre>
     * The owner receives a FeatureMembership if it is a Type, otherwise an OwningMembership.
     *
     * @param owner
     *            the existing declaration receiving the new part
     * @param name
     *            the declared name represented by $name
     * @return the new part usage
     */
    private Feature addPart(Element owner, String name) {
        Feature part = SysmlFactory.eINSTANCE.createPartUsage();
        part.setDeclaredName(name);
        Membership membership;
        if (owner instanceof Type) {
            membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        } else {
            membership = SysmlFactory.eINSTANCE.createOwningMembership();
        }
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(part);
        return part;
    }

    /**
     * Adds this SysML specialization to the existing $local declaration:
     * <pre>
     * part $local :> $source;
     * </pre>
     * The existing declarations and their containment are unchanged.
     *
     * @param local
     *            the existing subsetting feature represented by $local
     * @param source
     *            the existing subsetted feature represented by $source
     * @return the new explicit subsetting relationship
     */
    private Subsetting addSubsetting(Feature local, Feature source) {
        Subsetting subsetting = SysmlFactory.eINSTANCE.createSubsetting();
        subsetting.setSubsettingFeature(local);
        subsetting.setSubsettedFeature(source);
        local.getOwnedRelationship().add(subsetting);
        return subsetting;
    }

    private Feature addRootFeature() {
        Feature feature = SysmlFactory.eINSTANCE.createPartUsage();
        this.resource.getContents().add(feature);
        return feature;
    }

    private void addMember(Element owner, Element member) {
        var membership = SysmlFactory.eINSTANCE.createOwningMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(member);
    }

    private void redefine(Feature local, Feature source) {
        var redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        local.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(local);
        redefinition.setRedefinedFeature(source);
    }

    /**
     * Captures user-facing feedback from deletion operations.
     */
    private static final class CapturingFeedbackMessageService extends IFeedbackMessageService.NoOp {

        private final List<Message> messages = new ArrayList<>();

        @Override
        public void addFeedbackMessage(Message message) {
            this.messages.add(message);
        }

        @Override
        public List<Message> getFeedbackMessages() {
            return this.messages;
        }
    }
}
