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
package org.eclipse.syson.table.configurations.view.expressions;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.syson.application.expressions.dto.ExpressionTextualRepresentationInput;
import org.eclipse.syson.application.expressions.dto.ExpressionTextualRepresentationPayload;
import org.eclipse.syson.application.expressions.dto.FeatureValueExpressionPropertiesPayload;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.SysmlFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import reactor.core.publisher.Sinks;

/**
 * Verifies the expression editor's textual fallback for a configuration table row.
 *
 * @author Jerome Gout
 */
class CTVExpressionTextualRepresentationEventHandlerTest {

    /**
     * Queries a local attribute with two redefinition branches, then adds a competing default
     * and a local value. The editor preloads the unique most specific default, leaves ambiguous
     * defaults unset and prioritizes the local value.
     */
    @Test
    @DisplayName("GIVEN a diamond of redefinitions, WHEN loading the expression editor, THEN it preloads a unique inherited default or the local value")
    void preloadsOnlyAUniqueInheritedDefault() {
        // GIVEN a shared default and a more specific default on the second branch
        // part def Base { attribute speed default = 1; }
        // part def Left :> Base { attribute left :>> speed; }
        // part def Right :> Base { attribute right :>> speed default = 2; }
        // part def Derived :> Left, Right { attribute speed :>> Left::left, Right::right; }
        // The fixture only builds the relationships needed to resolve the expression for Derived::speed.
        AttributeUsage base = SysmlFactory.eINSTANCE.createAttributeUsage();
        AttributeUsage left = SysmlFactory.eINSTANCE.createAttributeUsage();
        AttributeUsage right = SysmlFactory.eINSTANCE.createAttributeUsage();
        AttributeUsage speed = SysmlFactory.eINSTANCE.createAttributeUsage();
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        derived.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(speed);
        this.addRedefinition(left, base);
        this.addRedefinition(right, base);
        this.addRedefinition(speed, left);
        this.addRedefinition(speed, right);
        this.addDefault(base, 1);
        this.addDefault(right, 2);
        ContextualFeatureChain chain = new ContextualFeatureChain(derived, List.of(speed));
        CTVExpressionTextualRepresentationEventHandler handler = new CTVExpressionTextualRepresentationEventHandler(new ChainObjectSearchService(chain));

        // WHEN loading the expression for the local attribute with one most specific default
        String uniqueDefault = this.loadText(handler);
        // THEN the editor preloads the more specific value from the second branch
        assertThat(uniqueDefault).isEqualTo("2");

        // WHEN both branches define their own defaults and the editor loads the expression again
        this.addDefault(left, 3);
        String ambiguousDefault = this.loadText(handler);
        // THEN the editor leaves the field empty
        assertThat(ambiguousDefault).isEmpty();

        // WHEN the local attribute defines a value and the editor loads the expression again
        this.addDefault(speed, 4);
        String localValue = this.loadText(handler);
        // THEN the editor preloads the local expression
        assertThat(localValue).isEqualTo("4");
    }

    /**
     * Loads a local initializer, then removes it and reloads the editor. Local flags are retained and absent values use table defaults.
     */
    @Test
    @DisplayName("GIVEN a local initializer, WHEN loading then removing it, THEN local properties are retained and absent values use table defaults")
    void loadsLocalPropertiesOrTableDefaults() {
        // GIVEN part def Context { attribute speed := 4; }
        // Textual names identify the Java variables; the model declarations remain anonymous.
        PartDefinition context = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage speed = SysmlFactory.eINSTANCE.createAttributeUsage();
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        context.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(speed);
        this.addDefault(speed, 4);
        FeatureValue value = (FeatureValue) speed.getOwnedRelationship().getFirst();
        value.setIsDefault(false);
        value.setIsInitial(true);
        ContextualFeatureChain chain = new ContextualFeatureChain(context, List.of(speed));
        CTVExpressionTextualRepresentationEventHandler handler = new CTVExpressionTextualRepresentationEventHandler(new ChainObjectSearchService(chain));

        // WHEN loading the local initializer
        ExpressionTextualRepresentationPayload local = this.loadPayload(handler);

        // THEN the editor preserves its text and flags
        assertThat(local.textualRepresentation()).isEqualTo("4");
        assertThat(local.featureValueProperties()).isEqualTo(new FeatureValueExpressionPropertiesPayload(false, true));

        // WHEN removing the initializer and reopening the editor
        speed.getOwnedRelationship().remove(value);
        ExpressionTextualRepresentationPayload empty = this.loadPayload(handler);

        // THEN an absent configuration uses the table's default value properties
        assertThat(empty.textualRepresentation()).isEmpty();
        assertThat(empty.featureValueProperties()).isEqualTo(new FeatureValueExpressionPropertiesPayload(true, false));
    }

    private void addDefault(AttributeUsage attribute, int value) {
        LiteralInteger expression = SysmlFactory.eINSTANCE.createLiteralInteger();
        expression.setValue(value);
        FeatureValue featureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        featureValue.setIsDefault(true);
        attribute.getOwnedRelationship().add(featureValue);
        featureValue.getOwnedRelatedElement().add(expression);
    }

    private void addRedefinition(AttributeUsage attribute, AttributeUsage redefinedAttribute) {
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        attribute.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(attribute);
        redefinition.setRedefinedFeature(redefinedAttribute);
    }

    private String loadText(CTVExpressionTextualRepresentationEventHandler handler) {
        return this.loadPayload(handler).textualRepresentation();
    }

    private ExpressionTextualRepresentationPayload loadPayload(CTVExpressionTextualRepresentationEventHandler handler) {
        Sinks.One<IPayload> payloadSink = Sinks.one();
        Sinks.Many<ChangeDescription> changeSink = Sinks.many().unicast().onBackpressureBuffer();
        IEditingContext editingContext = new IEditingContext.NoOp();
        ExpressionTextualRepresentationInput input = new ExpressionTextualRepresentationInput(UUID.randomUUID(), editingContext.getId(), "speed");
        handler.handle(payloadSink, changeSink, editingContext, input);
        return (ExpressionTextualRepresentationPayload) payloadSink.asMono().block(Duration.ofSeconds(1));
    }

    /**
     * Resolves the contextual feature chain under test.
     *
     * @author Jerome Gout
     */
    private static final class ChainObjectSearchService extends IObjectSearchService.NoOp {

        private final ContextualFeatureChain chain;

        ChainObjectSearchService(ContextualFeatureChain chain) {
            this.chain = chain;
        }

        @Override
        public Optional<Object> getObject(IEditingContext editingContext, String objectId) {
            return Optional.of(this.chain);
        }
    }
}
