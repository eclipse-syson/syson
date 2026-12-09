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
package org.eclipse.syson.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.emfjson.resource.JsonResourceFactoryImpl;
import org.eclipse.syson.services.messages.DeletionMessageService;
import org.eclipse.syson.services.messages.DeletionMessageServiceConfiguration;
import org.eclipse.syson.sysml.Behavior;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReturnParameterMembership;
import org.eclipse.syson.sysml.Subclassification;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies deletion rules for positional parameter redefinitions.
 *
 * @author Arthur Daussy
 */
class ParameterDeletionTest {

    private static final String PARENT = "Parent";

    private static final String CHILD = "Child";

    private static final String GRANDCHILD = "Grandchild";

    private final List<Message> feedback = new ArrayList<>();

    private final DeleteService deleteService = this.createDeleteService(new IFeedbackMessageService.NoOp() {
        @Override
        public void addFeedbackMessage(Message message) {
            ParameterDeletionTest.this.feedback.add(message);
        }
    });

    private Resource resource;

    @BeforeEach
    void setUp() {
        ResourceSet resourceSet = new ResourceSetImpl();
        this.resource = new JsonResourceFactoryImpl().createResource(URI.createURI("parameters.kerml"));
        resourceSet.getResources().add(this.resource);
        resourceSet.eAdapters().add(new ECrossReferenceAdapter());
    }

    @Test
    @DisplayName("GIVEN a mixed parameter signature, WHEN deleting its middle override, THEN it is cleared in place and the later positional override keeps its target")
    void clearMiddleParameterInMixedSignature() {
        // GIVEN this KerML model:
        // behavior Parent {
        //     in feature p1;
        //     in feature p2;
        //     in feature p3;
        // }
        // behavior Child :> Parent {
        //     in feature q1;
        //     in feature <local> p22 redefines Parent::p2 = 42;
        //     feature other;
        //     in feature q3;
        // }
        Behavior parent = this.addBehavior(PARENT, null);
        this.addParameter(parent, "p1");
        Feature p2 = this.addParameter(parent, "p2");
        Feature p3 = this.addParameter(parent, "p3");
        Behavior child = this.addBehavior(CHILD, parent);
        Feature q1 = this.addParameter(child, "q1");
        Feature p22 = this.addParameter(child, "p22");
        p22.setDeclaredShortName("local");
        Redefinition p22Redefinition = this.redefine(p22, p2);
        LiteralInteger literal = SysmlFactory.eINSTANCE.createLiteralInteger();
        literal.setValue(42);
        FeatureValue p22Value = SysmlFactory.eINSTANCE.createFeatureValue();
        p22Value.getOwnedRelatedElement().add(literal);
        p22.getOwnedRelationship().add(p22Value);
        Feature other = this.addFeature(child, "other", null);
        Feature q3 = this.addParameter(child, "q3");
        FeatureMembership p22Membership = p22.getOwningFeatureMembership();
        assertThat(q3.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(p3);

        // WHEN deleting the middle parameter twice, including after its local configuration has already been cleared.
        this.deleteService.deleteFromModel(p22);
        this.deleteService.deleteFromModel(p22);

        // THEN the same slot and explicit relationship survive, q3 still maps to p3, and one warning names Child::p22.
        assertThat(child.getOwnedFeature()).containsExactly(q1, p22, other, q3);
        assertThat(p22.getOwningFeatureMembership()).isSameAs(p22Membership);
        assertThat(p22.getDirection()).isEqualTo(FeatureDirectionKind.IN);
        assertThat(p22.getDeclaredName()).isNull();
        assertThat(p22.getDeclaredShortName()).isNull();
        assertThat(p22.effectiveName()).isEqualTo(p2.effectiveName());
        assertThat(p22.getOwnedRelationship()).containsExactly(p22Redefinition);
        assertThat(p22Value.eContainer()).isNull();
        assertThat(q3.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(p3);
        assertThat(this.feedback).singleElement().satisfies(message -> {
            assertThat(message.level()).isEqualTo(MessageLevel.WARNING);
            assertThat(message.body()).isEqualTo("Parameter 'Child::p22' could not be deleted because it would shift a later redefined parameter in the signature."
                    + " Its local configuration was cleared.");
        });
    }

    @Test
    @DisplayName("GIVEN an implicit intermediate parameter with an explicit dependent, WHEN the last local slot is deleted, THEN the dependent is retargeted to the inherited parameter")
    void redirectThroughDeletedLastLocalParameter() {
        // GIVEN this KerML model:
        // behavior Parent {
        //     in feature p;
        // }
        // behavior Child :> Parent {
        //     in feature q;
        // }
        // behavior Grandchild :> Child {
        //     in feature r redefines Child::q;
        // }
        Behavior parent = this.addBehavior(PARENT, null);
        Feature p = this.addParameter(parent, "p");
        Behavior child = this.addBehavior(CHILD, parent);
        Feature q = this.addParameter(child, "q");
        Behavior grandchild = this.addBehavior(GRANDCHILD, child);
        Feature r = this.addParameter(grandchild, "r");
        Redefinition rRedefinition = this.redefine(r, q);

        // WHEN deleting q, the last local parameter in Child.
        this.deleteService.deleteFromModel(q);

        // THEN q is removed and r keeps the same relationship with p as its new target.
        assertThat(child.getOwnedFeature()).isEmpty();
        assertThat(grandchild.getOwnedFeature()).containsExactly(r);
        assertThat(r.getOwnedRelationship()).containsExactly(rRedefinition);
        assertThat(rRedefinition.getRedefinedFeature()).isSameAs(p);
        assertThat(this.feedback).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an explicit local input and result, WHEN deleting the input, THEN the result does not make the input an intermediate parameter")
    void removeLastInputBeforeResult() {
        // GIVEN the equivalent SysML model:
        // calc def Parent {
        //     in p;
        //     return result;
        // }
        // calc def Child :> Parent {
        //     in q redefines Parent::p;
        //     return localResult redefines Parent::result;
        // }
        // EMF uses generic Behavior and Feature instances for the definitions and parameters.
        // Each return parameter has direction OUT and a ReturnParameterMembership.
        Behavior parent = this.addBehavior(PARENT, null);
        Feature p = this.addParameter(parent, "p");
        Feature result = this.addResult(parent, "result");
        Behavior child = this.addBehavior(CHILD, parent);
        Feature q = this.addParameter(child, "q");
        this.redefine(q, p);
        Feature localResult = this.addResult(child, "localResult");
        Redefinition localResultRedefinition = this.redefine(localResult, result);

        // WHEN deleting the last ordinary input, with the result declared after it.
        this.deleteService.deleteFromModel(q);

        // THEN the input declaration is removed, and the result keeps its separate role and mapping.
        assertThat(q.eResource()).isNull();
        assertThat(child.getOwnedFeature()).containsExactly(localResult);
        assertThat(localResult.getOwningFeatureMembership()).isInstanceOf(ReturnParameterMembership.class);
        assertThat(localResultRedefinition.getRedefinedFeature()).isSameAs(result);
        assertThat(this.feedback).isEmpty();
    }

    @Test
    @DisplayName("GIVEN two explicitly mapped inputs, WHEN deleting the first local override, THEN both explicit relationships and their slots are retained")
    void clearExplicitlyRedefinedParameter() {
        // GIVEN this KerML model:
        // behavior Parent {
        //     in feature p1;
        //     in feature p2;
        // }
        // behavior Child :> Parent {
        //     in feature q1 redefines Parent::p1;
        //     in feature q2 redefines Parent::p2;
        // }
        Behavior parent = this.addBehavior(PARENT, null);
        Feature p1 = this.addParameter(parent, "p1");
        Feature p2 = this.addParameter(parent, "p2");
        Behavior child = this.addBehavior(CHILD, parent);
        Feature q1 = this.addParameter(child, "q1");
        Feature q2 = this.addParameter(child, "q2");
        Redefinition q1Redefinition = this.redefine(q1, p1);
        Redefinition q2Redefinition = this.redefine(q2, p2);

        // WHEN deleting the first local override.
        this.deleteService.deleteFromModel(q1);

        // THEN it inherits the original name and both stored mappings remain in their original slots.
        assertThat(child.getOwnedFeature()).containsExactly(q1, q2);
        assertThat(q1.getDeclaredName()).isNull();
        assertThat(q1.getOwnedRedefinition()).containsExactly(q1Redefinition);
        assertThat(q2.getOwnedRedefinition()).containsExactly(q2Redefinition);
        assertThat(this.feedback).singleElement().satisfies(message -> {
            assertThat(message.level()).isEqualTo(MessageLevel.WARNING);
            assertThat(message.body()).isEqualTo(
                    "Parameter 'Child::q1' could not be deleted because it would shift a later redefined parameter in the signature."
                            + " Its local configuration was cleared.");
        });
    }

    @Test
    @DisplayName("GIVEN inherited positional parameters, WHEN deleting the original first parameter, THEN the cascade removes its implicit and explicit overrides and keeps later slots aligned")
    void cascadeThroughImplicitAndExplicitParameterRedefinitions() {
        // GIVEN this KerML model:
        // behavior Parent {
        //     in feature p1;
        //     in feature p2;
        // }
        // behavior Child :> Parent {
        //     in feature q1;
        //     in feature q2;
        // }
        // behavior Grandchild :> Child {
        //     in feature r1 redefines Child::q1;
        //     in feature r2;
        // }
        Behavior parent = this.addBehavior(PARENT, null);
        Feature p1 = this.addParameter(parent, "p1");
        Feature p2 = this.addParameter(parent, "p2");
        Behavior child = this.addBehavior(CHILD, parent);
        Feature q1 = this.addParameter(child, "q1");
        Feature q2 = this.addParameter(child, "q2");
        Behavior grandchild = this.addBehavior(GRANDCHILD, child);
        Feature r1 = this.addParameter(grandchild, "r1");
        Feature r2 = this.addParameter(grandchild, "r2");
        this.redefine(r1, q1);

        // WHEN deleting the original first parameter, including the first slots in the subtypes.
        this.deleteService.deleteFromModel(p1);

        // THEN deletion takes precedence over clearing, and the later parameters still correspond by position.
        assertThat(parent.getOwnedFeature()).containsExactly(p2);
        assertThat(child.getOwnedFeature()).containsExactly(q2);
        assertThat(grandchild.getOwnedFeature()).containsExactly(r2);
        assertThat(q2.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(p2);
        assertThat(r2.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(q2);
        assertThat(this.feedback).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a middle parameter with a nested redefinable feature, WHEN the parameter is cleared, THEN only the removed content starts a cascade")
    void cascadeFromContentOfClearedParameter() {
        // GIVEN this KerML model:
        // behavior Parent {
        //     in feature first;
        //     in feature second;
        // }
        // behavior Child :> Parent {
        //     in feature middle {
        //         feature nested;
        //     }
        //     in feature later;
        // }
        // behavior Grandchild :> Child {
        //     in feature descendant redefines Child::middle;
        // }
        // behavior Consumer {
        //     feature copy redefines Child::middle::nested;
        // }
        // The external redefinition is intentionally constructed across unrelated contexts to exercise the cascade.
        Behavior parent = this.addBehavior(PARENT, null);
        this.addParameter(parent, "first");
        Feature second = this.addParameter(parent, "second");
        Behavior child = this.addBehavior(CHILD, parent);
        Feature middle = this.addParameter(child, "middle");
        Feature nested = this.addFeature(middle, "nested", null);
        Feature later = this.addParameter(child, "later");
        Behavior grandchild = this.addBehavior(GRANDCHILD, child);
        Feature descendant = this.addParameter(grandchild, "descendant");
        Redefinition descendantRedefinition = this.redefine(descendant, middle);
        Behavior consumer = this.addBehavior("Consumer", null);
        Feature copy = this.addFeature(consumer, "copy", null);
        this.redefine(copy, nested);

        // WHEN clearing the redefined parameter by selecting it for deletion.
        this.deleteService.deleteFromModel(middle);

        // THEN nested and copy are removed, but the parameter and its own dependent keep their relationship.
        assertThat(middle.getOwnedFeature()).isEmpty();
        assertThat(copy.eResource()).isNull();
        assertThat(consumer.getOwnedFeature()).isEmpty();
        assertThat(child.getOwnedFeature()).containsExactly(middle, later);
        assertThat(descendant.getOwnedRelationship()).containsExactly(descendantRedefinition);
        assertThat(descendantRedefinition.getRedefinedFeature()).isSameAs(middle);
        assertThat(later.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(second);
        assertThat(this.feedback).hasSize(1);
    }

    @Test
    @DisplayName("GIVEN a local intermediate override, WHEN its owning behavior is deleted, THEN the override is removed with its owner")
    void deleteParameterWithItsOwner() {
        // GIVEN this KerML model:
        // behavior Parent {
        //     in feature first;
        //     in feature second;
        // }
        // behavior Child :> Parent {
        //     in feature middle;
        //     in feature later;
        // }
        Behavior parent = this.addBehavior(PARENT, null);
        Feature first = this.addParameter(parent, "first");
        Feature second = this.addParameter(parent, "second");
        Behavior child = this.addBehavior(CHILD, parent);
        Feature middle = this.addParameter(child, "middle");
        Feature later = this.addParameter(child, "later");

        // WHEN deleting the owning behavior instead of selecting middle directly.
        this.deleteService.deleteFromModel(child);

        // THEN both local slots are removed with the owner and no clear warning is reported.
        assertThat(this.resource.getContents()).containsExactly(parent);
        assertThat(middle.eResource()).isNull();
        assertThat(later.eResource()).isNull();
        assertThat(parent.getOwnedFeature()).containsExactly(first, second);
        assertThat(this.feedback).isEmpty();
    }

    /**
     * Adds the KerML declaration below to the test resource. The specialization clause is omitted when
     * {@code parent} is null.
     * <pre>
     * behavior $name :&gt; $parent;
     * </pre>
     *
     * @param name
     *            the declaration name
     * @param parent
     *            the existing general behavior, or null for a root
     * @return the new behavior
     */
    private Behavior addBehavior(String name, Behavior parent) {
        Behavior behavior = SysmlFactory.eINSTANCE.createBehavior();
        behavior.setDeclaredName(name);
        this.resource.getContents().add(behavior);
        if (parent != null) {
            Subclassification specialization = SysmlFactory.eINSTANCE.createSubclassification();
            behavior.getOwnedRelationship().add(specialization);
            specialization.setSubclassifier(behavior);
            specialization.setSuperclassifier(parent);
        }
        return behavior;
    }

    /**
     * Adds this KerML input to {@code owner}.
     * <pre>
     * in feature $name;
     * </pre>
     *
     * @param owner
     *            the existing behavior receiving the input
     * @param name
     *            the declared feature name
     * @return the new input
     */
    private Feature addParameter(Behavior owner, String name) {
        return this.addFeature(owner, name, FeatureDirectionKind.IN);
    }

    /**
     * Adds this KerML declaration to {@code owner}, omitting the direction clause if {@code direction} is null.
     * <pre>
     * $direction feature $name;
     * </pre>
     *
     * @param owner
     *            the existing type receiving the feature
     * @param name
     *            the declared feature name
     * @param direction
     *            the declared direction or null
     * @return the new feature
     */
    private Feature addFeature(Type owner, String name, FeatureDirectionKind direction) {
        Feature feature = SysmlFactory.eINSTANCE.createFeature();
        feature.setDeclaredName(name);
        feature.setDirection(direction);
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(feature);
        return feature;
    }

    /**
     * Adds a return parameter equivalent to this SysML declaration inside a calculation:
     * <pre>
     * return $name;
     * </pre>
     * The EMF fixture uses a generic Feature with direction OUT and a ReturnParameterMembership.
     *
     * @param owner
     *            the behavior receiving the result
     * @param name
     *            the declared result name
     * @return the new result
     */
    private Feature addResult(Behavior owner, String name) {
        Feature result = SysmlFactory.eINSTANCE.createFeature();
        result.setDeclaredName(name);
        result.setDirection(FeatureDirectionKind.OUT);
        ReturnParameterMembership membership = SysmlFactory.eINSTANCE.createReturnParameterMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(result);
        return result;
    }

    /**
     * Adds the KerML clause below to the existing declaration represented by {@code local}.
     * <pre>
     * redefines $target
     * </pre>
     *
     * @param local
     *            the local feature receiving the explicit redefinition
     * @param target
     *            the existing target feature
     * @return the stored relationship
     */
    private Redefinition redefine(Feature local, Feature target) {
        Redefinition relationship = SysmlFactory.eINSTANCE.createRedefinition();
        local.getOwnedRelationship().add(relationship);
        relationship.setRedefiningFeature(local);
        relationship.setRedefinedFeature(target);
        return relationship;
    }

    private DeleteService createDeleteService(IFeedbackMessageService feedbackService) {
        DeletionMessageServiceConfiguration configuration = new DeletionMessageServiceConfiguration();
        DeletionMessageService messages = new DeletionMessageService(configuration.createDeletionMessageSourceAccessor(new String[0], Locale.ENGLISH));
        return new DeleteService(feedbackService, messages);
    }

}
