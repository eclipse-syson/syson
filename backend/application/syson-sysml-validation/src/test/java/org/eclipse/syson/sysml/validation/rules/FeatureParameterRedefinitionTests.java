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
package org.eclipse.syson.sysml.validation.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.eclipse.sirius.components.interpreter.AQLInterpreter;
import org.eclipse.sirius.components.interpreter.Result;
import org.eclipse.sirius.components.interpreter.Status;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReturnParameterMembership;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks positional parameter validation independently of the other semantic constraints.
 *
 * @author adaussy
 */
@SuppressWarnings("checkstyle:MultipleStringLiterals")
public class FeatureParameterRedefinitionTests {

    @Test
    @DisplayName("GIVEN Behavior in parameters, WHEN the first explicitly redefines the second, THEN the positional violation is reported")
    public void validateBehaviorInputPositions() {
        // GIVEN (KerML notation)
        // behavior Base {
        //     in first;
        //     in second;
        // }
        // type Other {
        //     in feature unrelated;
        // }
        // behavior Derived specializes Base, Other {
        //     feature internal;
        //     in local;
        // }
        ParameterModel model = this.createPositionalParameterModel(SysmlFactory.eINSTANCE.createBehavior(), FeatureDirectionKind.IN);
        // Initially local implicitly redefines first; internal and the non-behavior Other impose no positions.
        this.assertRule(model.internal(), true);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);

        // WHEN local explicitly redefines second instead of first.
        Redefinition reordered = SysmlFactory.eINSTANCE.createRedefinition();
        reordered.setRedefiningFeature(model.local());
        reordered.setRedefinedFeature(model.second());
        model.local().getOwnedRelationship().add(reordered);

        // THEN Mapping local at position 1 to second at position 2 violates positional correspondence.
        this.assertRule(model.local(), false);
        // Removing the explicit relationship restores the implicit mapping to first.
        model.local().getOwnedRelationship().remove(reordered);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);
    }

    @Test
    @DisplayName("GIVEN Behavior out parameters, WHEN the first explicitly redefines the second, THEN the positional violation is reported")
    public void validateBehaviorOutputPositions() {
        // GIVEN (KerML notation)
        // behavior Base {
        //     out first;
        //     out second;
        // }
        // type Other {
        //     out feature unrelated;
        // }
        // behavior Derived specializes Base, Other {
        //     feature internal;
        //     out local;
        // }
        ParameterModel model = this.createPositionalParameterModel(SysmlFactory.eINSTANCE.createBehavior(), FeatureDirectionKind.OUT);
        // Initially local implicitly redefines first; internal and the non-behavior Other impose no positions.
        this.assertRule(model.internal(), true);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);

        // WHEN local explicitly redefines second instead of first.
        Redefinition reordered = SysmlFactory.eINSTANCE.createRedefinition();
        reordered.setRedefiningFeature(model.local());
        reordered.setRedefinedFeature(model.second());
        model.local().getOwnedRelationship().add(reordered);

        // THEN Mapping local at position 1 to second at position 2 violates positional correspondence.
        this.assertRule(model.local(), false);
        // Removing the explicit relationship restores the implicit mapping to first.
        model.local().getOwnedRelationship().remove(reordered);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);
    }

    @Test
    @DisplayName("GIVEN Step in parameters, WHEN the first explicitly redefines the second, THEN the positional violation is reported")
    public void validateStepInputPositions() {
        // GIVEN (KerML notation)
        // behavior Base {
        //     in first;
        //     in second;
        // }
        // type Other {
        //     in feature unrelated;
        // }
        // step Derived : Base {
        //     feature internal;
        //     in local;
        // }
        // Derived is constructed as a Step, with an additional specialization of Other.
        ParameterModel model = this.createPositionalParameterModel(SysmlFactory.eINSTANCE.createStep(), FeatureDirectionKind.IN);
        // Initially local implicitly redefines first; internal and the non-behavior Other impose no positions.
        this.assertRule(model.internal(), true);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);

        // WHEN local explicitly redefines second instead of first.
        Redefinition reordered = SysmlFactory.eINSTANCE.createRedefinition();
        reordered.setRedefiningFeature(model.local());
        reordered.setRedefinedFeature(model.second());
        model.local().getOwnedRelationship().add(reordered);

        // THEN Mapping local at position 1 to second at position 2 violates positional correspondence.
        this.assertRule(model.local(), false);
        // Removing the explicit relationship restores the implicit mapping to first.
        model.local().getOwnedRelationship().remove(reordered);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);
    }

    @Test
    @DisplayName("GIVEN Step out parameters, WHEN the first explicitly redefines the second, THEN the positional violation is reported")
    public void validateStepOutputPositions() {
        // GIVEN (KerML notation)
        // behavior Base {
        //     out first;
        //     out second;
        // }
        // type Other {
        //     out feature unrelated;
        // }
        // step Derived : Base {
        //     feature internal;
        //     out local;
        // }
        // Derived is constructed as a Step, with an additional specialization of Other.
        ParameterModel model = this.createPositionalParameterModel(SysmlFactory.eINSTANCE.createStep(), FeatureDirectionKind.OUT);
        // Initially local implicitly redefines first; internal and the non-behavior Other impose no positions.
        this.assertRule(model.internal(), true);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);

        // WHEN local explicitly redefines second instead of first.
        Redefinition reordered = SysmlFactory.eINSTANCE.createRedefinition();
        reordered.setRedefiningFeature(model.local());
        reordered.setRedefinedFeature(model.second());
        model.local().getOwnedRelationship().add(reordered);

        // THEN Mapping local at position 1 to second at position 2 violates positional correspondence.
        this.assertRule(model.local(), false);
        // Removing the explicit relationship restores the implicit mapping to first.
        model.local().getOwnedRelationship().remove(reordered);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);
    }

    @Test
    @DisplayName("GIVEN InvocationExpression in parameters, WHEN the first explicitly redefines the second, THEN the invocation mapping is exempt")
    public void preserveExplicitInvocationMapping() {
        // GIVEN (KerML outline; InvocationExpression is shown as abstract syntax, not a textual declaration)
        // behavior Base {
        //     in first;
        //     in second;
        // }
        // type Other {
        //     in feature unrelated;
        // }
        // InvocationExpression Derived specializes Base, Other {
        //     feature internal;
        //     in local;
        // }
        // Derived represents an invocation of Base and is constructed as an InvocationExpression.
        // An additional specialization of Other isolates the supertype-kind guard.
        ParameterModel model = this.createPositionalParameterModel(SysmlFactory.eINSTANCE.createInvocationExpression(), FeatureDirectionKind.IN);
        // Initially local implicitly redefines first; internal and the non-behavior Other impose no positions.
        this.assertRule(model.internal(), true);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);

        // WHEN local explicitly redefines second instead of first.
        Redefinition reordered = SysmlFactory.eINSTANCE.createRedefinition();
        reordered.setRedefiningFeature(model.local());
        reordered.setRedefinedFeature(model.second());
        model.local().getOwnedRelationship().add(reordered);

        // THEN Explicit invocation mappings are exempt from positional correspondence.
        this.assertRule(model.local(), true);
        // Removing the explicit relationship restores the implicit mapping to first.
        model.local().getOwnedRelationship().remove(reordered);
        assertThat(model.local().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.first());
        this.assertRule(model.local(), true);
    }

    @Test
    @DisplayName("GIVEN a function with outputs and a return parameter, WHEN validating positions, THEN only the return parameter is excluded")
    public void distinguishFunctionOutputsFromResults() {
        // GIVEN (KerML notation)
        // function Base {
        //     return result;
        //     in first;
        //     out output;
        // }
        // function Derived specializes Base {
        //     in localInput;
        //     return localResult;
        //     out localOutput;
        // }
        // Results occur at different declaration positions and must not shift ordinary parameters.
        ResultParameterModel model = this.createResultParameterModel(SysmlFactory.eINSTANCE.createFunction());

        // WHEN checking the parameter roles and their positional redefinitions.
        // THEN output and result share direction out, but only the result has a ReturnParameterMembership.
        assertThat(model.localOutput().getDirection()).isEqualTo(FeatureDirectionKind.OUT);
        assertThat(model.localResult().getDirection()).isEqualTo(FeatureDirectionKind.OUT);
        assertThat(model.localOutput().getOwningFeatureMembership()).isNotInstanceOf(ReturnParameterMembership.class);
        assertThat(model.localResult().getOwningFeatureMembership()).isInstanceOf(ReturnParameterMembership.class);
        assertThat(model.localInput().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.parentInput());
        assertThat(model.localOutput().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.parentOutput());
        assertThat(model.localResult().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.parentResult());
        this.assertRule(model.localInput(), true);
        this.assertRule(model.localOutput(), true);
        this.assertRule(model.localResult(), true);
    }

    @Test
    @DisplayName("GIVEN an expression with outputs and a return parameter, WHEN validating positions, THEN only the return parameter is excluded")
    public void distinguishExpressionOutputsFromResults() {
        // GIVEN (KerML notation)
        // function Base {
        //     return result;
        //     in first;
        //     out output;
        // }
        // expr Derived : Base {
        //     in localInput;
        //     return localResult;
        //     out localOutput;
        // }
        // Derived is constructed as an Expression directly specializing Base; only parameter matching is checked.
        // Results occur at different declaration positions and must not shift ordinary parameters.
        ResultParameterModel model = this.createResultParameterModel(SysmlFactory.eINSTANCE.createExpression());

        // WHEN checking the parameter roles and their positional redefinitions.
        // THEN output and result share direction out, but only the result has a ReturnParameterMembership.
        assertThat(model.localOutput().getDirection()).isEqualTo(FeatureDirectionKind.OUT);
        assertThat(model.localResult().getDirection()).isEqualTo(FeatureDirectionKind.OUT);
        assertThat(model.localOutput().getOwningFeatureMembership()).isNotInstanceOf(ReturnParameterMembership.class);
        assertThat(model.localResult().getOwningFeatureMembership()).isInstanceOf(ReturnParameterMembership.class);
        assertThat(model.localInput().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.parentInput());
        assertThat(model.localOutput().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.parentOutput());
        assertThat(model.localResult().getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(model.parentResult());
        this.assertRule(model.localInput(), true);
        this.assertRule(model.localOutput(), true);
        this.assertRule(model.localResult(), true);
    }

    @Test
    @DisplayName("GIVEN a Behavior input without a corresponding parent position, WHEN validating its redefinition, THEN no target is required")
    public void validateBehaviorWithoutParentPosition() {
        // GIVEN (KerML notation)
        // behavior Base;
        // behavior Derived specializes Base {
        //     in local;
        // }
        Feature local = this.createParameterWithoutParentPosition(SysmlFactory.eINSTANCE.createBehavior());

        // WHEN checking local against Base's empty parameter list.
        // THEN no inherited position requires a redefinition.
        this.assertRule(local, true);
    }

    @Test
    @DisplayName("GIVEN a Step input without a corresponding parent position, WHEN validating its redefinition, THEN no target is required")
    public void validateStepWithoutParentPosition() {
        // GIVEN (KerML notation)
        // behavior Base;
        // step Derived : Base {
        //     in local;
        // }
        // Derived is constructed programmatically as a Step specializing Base.
        Feature local = this.createParameterWithoutParentPosition(SysmlFactory.eINSTANCE.createStep());

        // WHEN checking local against Base's empty parameter list.
        // THEN no inherited position requires a redefinition.
        this.assertRule(local, true);
    }

    @Test
    @DisplayName("GIVEN an InvocationExpression input without a corresponding parent position, WHEN validating its redefinition, THEN no target is required")
    public void validateInvocationExpressionWithoutParentPosition() {
        // GIVEN (KerML outline; InvocationExpression is shown as abstract syntax, not a textual declaration)
        // behavior Base;
        // InvocationExpression Derived specializes Base {
        //     in local;
        // }
        // Derived is constructed programmatically as an InvocationExpression specializing Base.
        Feature local = this.createParameterWithoutParentPosition(SysmlFactory.eINSTANCE.createInvocationExpression());

        // WHEN checking local against Base's empty parameter list.
        // THEN no inherited position requires a redefinition.
        this.assertRule(local, true);
    }

    @Test
    @DisplayName("GIVEN a feature without an owning type, WHEN validating parameter correspondence, THEN no redefinition is required")
    public void validateFeatureWithoutOwningType() {
        // GIVEN a detached KerML feature with no containing type.
        // feature detached;
        Feature feature = SysmlFactory.eINSTANCE.createFeature();
        feature.setDeclaredName("detached");

        // WHEN checking the feature for positional parameter correspondence.
        // THEN the rule is inapplicable because there is no owning behavior or step.
        this.assertRule(feature, true);
    }

    /**
     * Adds this KerML feature to an existing owner:
     * <pre>{@code
     * ${owner} {
     *     ${direction} feature ${name};
     * }
     * }</pre>
     *
     * @param owner the existing type receiving the feature; its other members are retained
     * @param name the feature's declared name
     * @param direction the in/out direction; null omits the direction and creates an ordinary undirected feature
     * @return the added feature, owned through a FeatureMembership
     */
    private Feature addFeature(Type owner, String name, FeatureDirectionKind direction) {
        Feature feature = SysmlFactory.eINSTANCE.createFeature();
        feature.setDeclaredName(name);
        feature.setDirection(direction);
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        membership.getOwnedRelatedElement().add(feature);
        owner.getOwnedRelationship().add(membership);
        return feature;
    }

    /**
     * Adds this KerML result declaration to an existing function or expression:
     * <pre>{@code
     * ${owner} {
     *     return ${name};
     * }
     * }</pre>
     *
     * @param owner the existing Function or Expression receiving the result; other members are retained
     * @param name the result's declared name
     * @return the added out feature, owned through a ReturnParameterMembership
     */
    private Feature addResult(Type owner, String name) {
        Feature feature = SysmlFactory.eINSTANCE.createFeature();
        feature.setDeclaredName(name);
        feature.setDirection(FeatureDirectionKind.OUT);
        ReturnParameterMembership membership = SysmlFactory.eINSTANCE.createReturnParameterMembership();
        membership.getOwnedRelatedElement().add(feature);
        owner.getOwnedRelationship().add(membership);
        return feature;
    }

    /**
     * Adds a specialization between existing elements (KerML abstract-syntax outline):
     * <pre>{@code
     * ${specific} specializes ${general};
     * }</pre>
     * The relationship is added directly to the specific element; no existing relationships are removed.
     *
     * @param specific the existing specializing type
     * @param general the existing supertype
     */
    private void addSpecialization(Type specific, Type general) {
        Specialization specialization = SysmlFactory.eINSTANCE.createSpecialization();
        specialization.setSpecific(specific);
        specialization.setGeneral(general);
        specific.getOwnedRelationship().add(specialization);
    }

    private void assertRule(Feature feature, boolean expected) {
        SysONValidationRulesProvider provider = new SysONValidationRulesProvider();
        AQLInterpreter interpreter = new AQLInterpreter(provider.getAQLServiceClasses(), provider.getAQLServiceInstances(), provider.getEPackages());
        Result result = interpreter.evaluateExpression(Map.of("self", feature), SysMLValidationRule.checkFeatureParameterRedefinition.expression());
        assertThat(result.getStatus()).isEqualTo(Status.OK);
        assertThat(result.asBoolean()).contains(expected);
    }

    /**
     * Creates the positional parameter model (KerML abstract-syntax outline):
     * <pre>{@code
     * behavior Base {
     *     ${direction} first;
     *     ${direction} second;
     * }
     * type Other {
     *     ${direction} feature unrelated;
     * }
     * ${ownerKind} Derived specializes Base, Other {
     *     feature internal;
     *     ${direction} local;
     * }
     * }</pre>
     * The owner kind is supplied as an actual Behavior, Step or InvocationExpression instance.
     * For a Behavior this corresponds to a behavior declaration; Step and invocation specializations
     * are constructed directly as model relationships, rather than parsed from this outline.
     *
     * @param owner the fresh owner instance determining ownerKind; renamed Derived and populated with both specializations and local features
     * @param direction IN or OUT, applied to first, second, unrelated and local; internal remains undirected
     * @return the parent parameters and local features used to inspect and change positional mappings
     */
    private ParameterModel createPositionalParameterModel(Type owner, FeatureDirectionKind direction) {
        Type base = SysmlFactory.eINSTANCE.createBehavior();
        base.setDeclaredName("Base");
        Feature first = this.addFeature(base, "first", direction);
        Feature second = this.addFeature(base, "second", direction);
        Type other = SysmlFactory.eINSTANCE.createType();
        other.setDeclaredName("Other");
        this.addFeature(other, "unrelated", direction);
        owner.setDeclaredName("Derived");
        this.addSpecialization(owner, base);
        this.addSpecialization(owner, other);
        Feature internal = this.addFeature(owner, "internal", null);
        Feature local = this.addFeature(owner, "local", direction);
        return new ParameterModel(first, second, internal, local);
    }

    /**
     * Creates a local input without an inherited parameter position (KerML abstract-syntax outline):
     * <pre>{@code
     * behavior Base;
     * ${ownerKind} Derived specializes Base {
     *     in local;
     * }
     * }</pre>
     * Base has no parameters. The outline denotes direct model relationships for Step and InvocationExpression.
     *
     * @param owner the fresh Behavior, Step or InvocationExpression determining ownerKind; renamed Derived and populated with a specialization and input
     * @return the local input feature
     */
    private Feature createParameterWithoutParentPosition(Type owner) {
        Type base = SysmlFactory.eINSTANCE.createBehavior();
        base.setDeclaredName("Base");
        owner.setDeclaredName("Derived");
        this.addSpecialization(owner, base);
        return this.addFeature(owner, "local", FeatureDirectionKind.IN);
    }

    /**
     * Creates ordinary parameters and results at different declaration positions (KerML outline):
     * <pre>{@code
     * function Base {
     *     return result;
     *     in first;
     *     out output;
     * }
     * ${ownerKind} Derived specializes Base {
     *     in localInput;
     *     return localResult;
     *     out localOutput;
     * }
     * }</pre>
     * ownerKind is Function or Expression. The Function case is a function declaration;
     * the Expression case denotes a programmatically constructed expression specializing Base.
     * Both results have direction out and ReturnParameterMembership; output and localOutput
     * are ordinary out parameters with FeatureMembership.
     *
     * @param owner the fresh Function or Expression determining ownerKind; renamed Derived and populated with a specialization and three parameters
     * @return the parent and local parameters, retaining their distinct declaration positions
     */
    private ResultParameterModel createResultParameterModel(Type owner) {
        Type base = SysmlFactory.eINSTANCE.createFunction();
        base.setDeclaredName("Base");
        Feature parentResult = this.addResult(base, "result");
        Feature parentInput = this.addFeature(base, "first", FeatureDirectionKind.IN);
        Feature parentOutput = this.addFeature(base, "output", FeatureDirectionKind.OUT);
        owner.setDeclaredName("Derived");
        this.addSpecialization(owner, base);
        Feature localInput = this.addFeature(owner, "localInput", FeatureDirectionKind.IN);
        Feature localResult = this.addResult(owner, "localResult");
        Feature localOutput = this.addFeature(owner, "localOutput", FeatureDirectionKind.OUT);
        return new ResultParameterModel(parentResult, parentInput, parentOutput, localInput, localResult, localOutput);
    }

    /**
     * Ordinary parameter model elements used to inspect and change positional mappings.
     */
    private record ParameterModel(Feature first, Feature second, Feature internal, Feature local) {
    }

    /**
     * Parent and local parameters whose return memberships must not shift ordinary positions.
     */
    private record ResultParameterModel(Feature parentResult, Feature parentInput, Feature parentOutput, Feature localInput, Feature localResult, Feature localOutput) {
    }
}
