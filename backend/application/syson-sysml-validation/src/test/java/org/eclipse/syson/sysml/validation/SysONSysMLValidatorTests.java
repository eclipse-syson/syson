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
package org.eclipse.syson.sysml.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.util.BasicDiagnostic;
import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EValidator;
import org.eclipse.emf.ecore.impl.EValidatorRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.emf.services.JSONResourceFactory;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.interpreter.AQLInterpreter;
import org.eclipse.sirius.components.interpreter.Result;
import org.eclipse.sirius.components.interpreter.Status;
import org.eclipse.syson.services.api.ISysONResourceService;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.Subclassification;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.validation.rules.AbstractDynamicValidationRule;
import org.eclipse.syson.sysml.validation.rules.SysMLValidationRule;
import org.eclipse.syson.sysml.validation.rules.SysONValidationRule;
import org.eclipse.syson.sysml.validation.rules.SysONValidationRulesProvider;
import org.eclipse.syson.sysml.validation.rules.ValidationRule;
import org.eclipse.syson.sysml.validation.rules.api.IValidationRule;
import org.eclipse.syson.sysml.validation.rules.api.IValidationRulesProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Checks that only successfully evaluated, false constraints produce model diagnostics.
 *
 * @author adaussy
 */
@SuppressWarnings("checkstyle:MultipleStringLiterals")
public class SysONSysMLValidatorTests {

    private static final String REQUIRED_FEATURES_MESSAGE = "A redefinition requires both a redefining feature and a redefined feature. "
            + "Select both features, or remove this incomplete relationship.";

    private final Logger logger = (Logger) LoggerFactory.getLogger(SysONSysMLValidator.class);

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @AfterEach
    public void detachLogAppender() {
        this.logger.detachAppender(this.appender);
        this.appender.stop();
    }

    @BeforeEach
    public void initializeLogAppender() {
        this.appender.start();
        this.logger.addAppender(this.appender);
    }

    @Test
    @DisplayName("GIVEN a broken rule and a violated rule, WHEN validating a feature, THEN validation continues and reports only the violation")
    public void validateContinuesAfterEvaluationFailure() {
        // GIVEN
        AttributeUsage feature = this.createFeature();
        IValidationRule brokenRule = this.createRule("brokenRule", "aql:self.missingOperation()");
        IValidationRule violatedRule = this.createRule("violatedRule", "aql:false");
        SysONSysMLValidator validator = this.createValidator(brokenRule, violatedRule);
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren()).singleElement().satisfies(diagnostic -> {
            assertThat(diagnostic.getSource()).isEqualTo("violatedRule");
            assertThat(diagnostic.getData()).isEqualTo(List.of(feature));
        });
        assertThat(this.appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("brokenRule", "local-feature");
        });
    }

    @Test
    @DisplayName("GIVEN a rule throwing a parser exception followed by a violated rule, WHEN validating a feature, THEN only the violation is reported")
    public void validateContinuesAfterParserException() {
        // GIVEN an attribute with a rule whose integer literal overflows the AQL parser, followed by a violated rule.
        // attribute speed;
        AttributeUsage feature = this.createFeature();
        String expression = "aql:2147483648 = 0";
        IValidationRule brokenRule = this.createRule("brokenRule", expression);
        IValidationRule violatedRule = this.createRule("violatedRule", "aql:false");
        SysONSysMLValidator validator = this.createValidator(brokenRule, violatedRule);
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN validating both rules, the parser throws before the first evaluation returns a result.
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN the second rule still reports its violation on the same attribute, without a technical diagnostic.
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren()).singleElement().satisfies(diagnostic -> {
            assertThat(diagnostic.getSource()).isEqualTo("violatedRule");
            assertThat(diagnostic.getData()).isEqualTo(List.of(feature));
        });
        assertThat(this.appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("brokenRule", "memory:/validation.sysml#local-feature", expression);
            assertThat(event.getThrowableProxy()).isNotNull();
            assertThat(event.getThrowableProxy().getClassName()).isEqualTo(NumberFormatException.class.getName());
        });
    }

    @Test
    @DisplayName("GIVEN a feature without a resource, WHEN a constraint is violated, THEN its diagnostic is produced without an exception")
    public void validateDetachedFeatureViolation() {
        // GIVEN
        AttributeUsage feature = this.createFeature();
        feature.eResource().getContents().remove(feature);
        SysONSysMLValidator validator = this.createValidator(this.createRule("violatedRule", "aql:false"));
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren()).singleElement().satisfies(diagnostic -> {
            assertThat(diagnostic.getSource()).isEqualTo("violatedRule");
            assertThat(diagnostic.getData()).isEqualTo(List.of(feature));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"aql:self.missingOperation()", "aql:2147483648 = 0"})
    @DisplayName("GIVEN a broken rule and a violated rule, WHEN validating an editing context, THEN only the model diagnostic is returned")
    public void validateEditingContextKeepsOnlyModelDiagnostics(String expression) {
        // GIVEN an attribute and a broken rule, either returning an unsuccessful result or throwing a parser exception.
        // attribute speed;
        AttributeUsage feature = this.createFeature();
        ResourceSet resourceSet = new ResourceSetImpl();
        resourceSet.getResources().add(feature.eResource());
        IEMFEditingContext editingContext = mock(IEMFEditingContext.class);
        when(editingContext.getDomain()).thenReturn(new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack(), resourceSet));
        SysONSysMLValidator validator = this.createValidator(
                this.createRule("brokenRule", expression), this.createRule("violatedRule", "aql:false"));
        EValidator.Registry registry = new EValidatorRegistryImpl();
        registry.put(SysmlPackage.eINSTANCE, validator);
        SysONSysMLValidationService service = new SysONSysMLValidationService(registry, mock(ISysONResourceService.class));

        // WHEN the validation service checks the editing context, including the violated rule after the broken one.
        List<Object> diagnostics = service.validate((IEditingContext) editingContext);

        // THEN only the second rule's model violation is returned; the technical failure stays in the server log.
        assertThat(diagnostics).singleElement().isInstanceOfSatisfying(Diagnostic.class, diagnostic -> {
            assertThat(diagnostic.getSource()).isEqualTo("violatedRule");
            assertThat(diagnostic.getSeverity()).isEqualTo(Diagnostic.WARNING);
            assertThat(diagnostic.getData()).isEqualTo(List.of(feature));
        });
        assertThat(this.appender.list).singleElement().satisfies(event ->
                assertThat(event.getFormattedMessage()).contains("brokenRule", "local-feature"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"aql:self.", "aql:self.missingOperation()", "aql:2147483648 = 0", "aql:42", "aql:null", "aql:'true'", "aql:'false'",
        "aql:Sequence{self.missingOperation(), true}->last()", "aql:Sequence{self.missingOperation(), false}->last()"})
    @DisplayName("GIVEN an unsuccessful AQL evaluation or non-Boolean result, WHEN validating a feature, THEN only a server warning is produced")
    public void validateEvaluationFailureIsOnlyLogged(String expression) {
        // GIVEN an attribute and a rule whose expression fails to evaluate or returns a non-Boolean value.
        // attribute speed;
        AttributeUsage feature = this.createFeature();
        SysONSysMLValidator validator = this.createValidator(this.createRule("brokenRule", expression));
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN evaluating the rule through the validator.
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN the inconclusive check is logged without claiming a model violation.
        assertThat(valid).isTrue();
        assertThat(diagnostics.getChildren()).isEmpty();
        assertThat(this.appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("brokenRule", "local-feature", expression);
        });
    }

    @Test
    @DisplayName("GIVEN an AQL expression with an unresolved service call, WHEN evaluating it, THEN true can accompany a non-OK status")
    public void validateFailedEvaluationCanStillReturnTrue() {
        // GIVEN
        AttributeUsage feature = this.createFeature();
        String expression = "aql:Sequence{self.missingOperation(), true}->last()";
        AQLInterpreter interpreter = new AQLInterpreter(List.of(), List.of(SysmlPackage.eINSTANCE));

        // WHEN
        Result result = interpreter.evaluateExpression(Map.of("self", feature), expression);

        // THEN
        assertThat(result.getStatus()).isNotEqualTo(Status.OK);
        assertThat(result.asObject()).contains(true);
    }

    @ParameterizedTest
    @CsvSource({
        "aql:self.declaredName, java.lang.String",
        "aql:Sequence{self.declaredName}, java.util.ArrayList"
    })
    @DisplayName("GIVEN a rule returning model content, WHEN validating an attribute, THEN the warning logs the result type without its value")
    public void validateLogsResultTypeWithoutModelValue(String expression, String resultType) {
        // GIVEN an attribute and a rule returning either its name or a sequence containing that name.
        // attribute InternalProjectName;
        AttributeUsage feature = this.createFeature();
        feature.setDeclaredName("InternalProjectName");
        SysONSysMLValidator validator = this.createValidator(this.createRule("brokenRule", expression));
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN evaluating the non-Boolean rule through the validator.
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN the inconclusive check keeps its troubleshooting context without copying model content into the log.
        assertThat(valid).isTrue();
        assertThat(diagnostics.getChildren()).isEmpty();
        assertThat(this.appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage())
                    .contains("brokenRule", "memory:/validation.sysml#local-feature", "status=OK", "resultType=" + resultType, "expression=" + expression)
                    .doesNotContain("InternalProjectName");
        });
    }

    @Test
    @DisplayName("GIVEN a rule with an absent result, WHEN validating an attribute, THEN the warning identifies the absent value")
    public void validateLogsAbsentResult() {
        // GIVEN an attribute and a rule returning no value.
        // attribute speed;
        AttributeUsage feature = this.createFeature();
        SysONSysMLValidator validator = this.createValidator(this.createRule("brokenRule", "aql:null"));
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN evaluating the rule through the validator.
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN the missing result is explicit in the server warning and produces no model diagnostic.
        assertThat(valid).isTrue();
        assertThat(diagnostics.getChildren()).isEmpty();
        assertThat(this.appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("brokenRule", "memory:/validation.sysml#local-feature", "resultType=<absent>", "expression=aql:null");
        });
    }

    @Test
    @DisplayName("GIVEN a satisfied constraint, WHEN validating a feature, THEN no diagnostic or server warning is produced")
    public void validateSatisfiedConstraint() {
        // GIVEN
        AttributeUsage feature = this.createFeature();
        SysONSysMLValidator validator = this.createValidator(this.createRule("satisfiedRule", "aql:true"));
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN
        assertThat(valid).isTrue();
        assertThat(diagnostics.getChildren()).isEmpty();
        assertThat(this.appender.list).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a violated constraint, WHEN validating a feature, THEN the expected model diagnostic is produced")
    public void validateViolatedConstraint() {
        // GIVEN
        AttributeUsage feature = this.createFeature();
        SysONSysMLValidator validator = this.createValidator(this.createRule("violatedRule", "aql:false"));
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN
        boolean valid = validator.validate(feature, diagnostics, Map.of());

        // THEN
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren()).singleElement().satisfies(diagnostic -> {
            assertThat(diagnostic.getSource()).isEqualTo("violatedRule");
            assertThat(diagnostic.getSeverity()).isEqualTo(Diagnostic.WARNING);
            assertThat(diagnostic.getData()).isEqualTo(List.of(feature));
            assertThat(diagnostic.getMessage()).isEqualTo(
                    "#violatedRule·····[memory:/validation.sysml/speed]‎·····Constraint on type 'sysml:AttributeUsage' is not respected: Test constraint.");
        });
        assertThat(this.appender.list).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a complete redefinition owned by a type, WHEN validating it, THEN integrity checks accept the separate relationship")
    public void validateSeparateRedefinition() {
        // GIVEN Base::speed and Derived::speed linked by a complete redefinition owned by Derived itself.
        RedefinitionModel model = this.createRedefinitionModel();
        model.local().getOwningType().getOwnedRelationship().add(model.redefinition());
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN validating this separate declaration instead of requiring containment in the local feature.
        boolean valid = this.createRedefinitionValidator().validate(model.redefinition(), diagnostics, Map.of());

        // THEN endpoint presence is sufficient for this structural check; ownership is not silently rewritten.
        assertThat(valid)
                .isTrue();
        assertThat(diagnostics.getChildren())
                .isEmpty();
        assertThat(model.redefinition().getOwningRelatedElement())
                .isSameAs(model.local().getOwningType());
        assertThat(model.redefinition().getRedefiningFeature())
                .isSameAs(model.local());
    }

    @Test
    @DisplayName("GIVEN a stored redefinition of an inherited feature, WHEN inheritance is removed and restored, THEN the accessibility warning appears and clears")
    public void validateRedefinitionAccessibilityAfterInheritanceChanges() {
        // GIVEN a complete redefinition of Base::speed stored on Derived::speed.
        // part def Base {
        //     attribute speed;
        // }
        // part def Derived :> Base {
        //     attribute speed :>> Base::speed;
        // }
        RedefinitionModel model = this.createRedefinitionModel();
        Redefinition redefinition = model.redefinition();
        Type derived = model.local().getOwningType();
        SysONSysMLValidator validator = new SysONSysMLValidator(new SysONValidationRulesProvider());

        // WHEN validating the stored redefinition with Derived :> Base in place.
        BasicDiagnostic withInheritance = new BasicDiagnostic();
        boolean validWithInheritance = validator.validate(redefinition, withInheritance, Map.of());

        // THEN the inherited target is accessible and validation reports no diagnostics.
        assertThat(validWithInheritance).isTrue();
        assertThat(withInheritance.getChildren()).isEmpty();

        // WHEN removing Derived :> Base and validating the same stored redefinition.
        derived.getOwnedRelationship().remove(model.specialization());
        BasicDiagnostic withoutInheritance = new BasicDiagnostic();
        boolean validWithoutInheritance = validator.validate(redefinition, withoutInheritance, Map.of());

        // THEN validation fails with a single accessibility warning on the stored redefinition.
        assertThat(validWithoutInheritance).isFalse();
        assertThat(withoutInheritance.getChildren())
                .singleElement()
                .satisfies(diagnostic -> {
                    assertThat(diagnostic.getSource()).isEqualTo(SysMLValidationRule.validateSubsettingFeaturingTypes.ruleName());
                    assertThat(diagnostic.getSeverity()).isEqualTo(Diagnostic.WARNING);
                    assertThat(diagnostic.getData()).singleElement().isSameAs(redefinition);
                });

        // WHEN restoring Derived :> Base and validating the same stored redefinition again.
        derived.getOwnedRelationship().add(model.specialization());
        BasicDiagnostic withRestoredInheritance = new BasicDiagnostic();
        boolean validWithRestoredInheritance = validator.validate(redefinition, withRestoredInheritance, Map.of());

        // THEN validation succeeds again and the warning is gone.
        assertThat(validWithRestoredInheritance).isTrue();
        assertThat(withRestoredInheritance.getChildren()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a stored redefinition, WHEN its target moves to an unrelated type, THEN the diagnostic names both features")
    public void validateRedefinitionAccessibilityAfterMovingTarget() {
        // GIVEN a redefinition of Base::speed and an unrelated type Other.
        // part def Base {
        //     attribute speed;
        // }
        // part def Derived :> Base {
        //     attribute speed :>> Base::speed;
        // }
        // part def Other;
        RedefinitionModel model = this.createRedefinitionModel();
        Redefinition redefinition = model.redefinition();
        PartDefinition other = SysmlFactory.eINSTANCE.createPartDefinition();
        other.setDeclaredName("Other");
        model.resource().getContents().add(other);
        SysONSysMLValidator validator = new SysONSysMLValidator(new SysONValidationRulesProvider());

        // WHEN moving the target's membership to Other while preserving the redefinition link.
        other.getOwnedRelationship().add(model.source().getOwningRelationship());
        BasicDiagnostic diagnostics = new BasicDiagnostic();
        boolean valid = validator.validate(redefinition, diagnostics, Map.of());

        // THEN the warning reports the target at its new location and still points to the stored relationship.
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren())
                .singleElement()
                .satisfies(diagnostic -> {
                    assertThat(diagnostic.getSource()).isEqualTo(SysMLValidationRule.validateSubsettingFeaturingTypes.ruleName());
                    assertThat(diagnostic.getSeverity()).isEqualTo(Diagnostic.WARNING);
                    assertThat(diagnostic.getData()).singleElement().isSameAs(redefinition);
                    assertThat(diagnostic.getMessage()).isEqualTo(
                            "'Derived::speed' cannot redefine 'Other::speed' because the target feature is inaccessible from the source feature's context. "
                                    + "[memory:/redefinitions.sysml/Derived::speed::<Redefinition#1>]");
                });

        // WHEN a second stored relationship between the same features is added and validated independently.
        Redefinition secondRedefinition = SysmlFactory.eINSTANCE.createRedefinition();
        secondRedefinition.setRedefiningFeature(model.local());
        secondRedefinition.setRedefinedFeature(model.source());
        model.local().getOwnedRelationship().add(secondRedefinition);
        BasicDiagnostic secondDiagnostic = new BasicDiagnostic();
        boolean validSecondRedefinition = validator.validate(secondRedefinition, secondDiagnostic, Map.of());

        // THEN the same feature names are displayed with a distinct relationship index.
        assertThat(validSecondRedefinition).isFalse();
        assertThat(secondDiagnostic.getChildren()).singleElement().satisfies(diagnostic ->
                assertThat(diagnostic.getMessage()).endsWith("[memory:/redefinitions.sysml/Derived::speed::<Redefinition#2>]"));
    }

    @Test
    @DisplayName("GIVEN a feature under a parent that loses its inherited name, WHEN validating its redefinition, THEN the diagnostic retains the enclosing path")
    public void validateRedefinitionUnderAnAnonymousPart() {
        // GIVEN this model with a sibling part before the container of the local redefinition.
        // part def Base {
        //     part parent {
        //         attribute speed;
        //     }
        // }
        // part def Derived :> Base {
        //     part;
        //     :>> parent {
        //         :>> speed;
        //     }
        // }
        RedefinitionModel model = this.createRedefinitionModel();
        Type base = model.source().getOwningType();
        Type derived = model.local().getOwningType();
        PartUsage inheritedParent = SysmlFactory.eINSTANCE.createPartUsage();
        inheritedParent.setDeclaredName("parent");
        FeatureMembership inheritedMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        inheritedMembership.getOwnedRelatedElement().add(inheritedParent);
        base.getOwnedRelationship().add(inheritedMembership);
        inheritedParent.getOwnedRelationship().add(model.source().getOwningRelationship());
        PartUsage localParent = SysmlFactory.eINSTANCE.createPartUsage();
        for (PartUsage part : List.of(SysmlFactory.eINSTANCE.createPartUsage(), localParent)) {
            FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
            membership.getOwnedRelatedElement().add(part);
            derived.getOwnedRelationship().add(membership);
        }
        localParent.getOwnedRelationship().add(model.local().getOwningRelationship());
        model.local().setDeclaredName(null);
        Redefinition parentRedefinition = SysmlFactory.eINSTANCE.createRedefinition();
        parentRedefinition.setRedefiningFeature(localParent);
        parentRedefinition.setRedefinedFeature(inheritedParent);
        localParent.getOwnedRelationship().add(parentRedefinition);
        SysONSysMLValidator validator = new SysONSysMLValidator(new SysONValidationRulesProvider());
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN removing the parent's redefinition, which supplied its name and gave access to Base::parent::speed.
        localParent.getOwnedRelationship().remove(parentRedefinition);
        boolean valid = validator.validate(model.redefinition(), diagnostics, Map.of());

        // THEN the path keeps Derived and distinguishes the anonymous parent from the preceding PartUsage.
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren()).singleElement().satisfies(diagnostic ->
                assertThat(diagnostic.getMessage()).isEqualTo(
                        "'Derived::<PartUsage#2>::speed' cannot redefine 'Base::parent::speed' because the target feature is inaccessible from the source feature's context. "
                                + "[memory:/redefinitions.sysml/Derived::<PartUsage#2>::speed::<Redefinition#1>]"));
    }

    @ParameterizedTest(name = "{0} ({2})")
    @CsvSource({
        "Subsetting, subsettedFeature, subsets, subset",
        "CrossSubsetting, crossedFeature, crosses, cross",
        "ReferenceSubsetting, referencedFeature, references, reference"
    })
    @DisplayName("GIVEN an inaccessible subsetting target, WHEN validating the relationship, THEN the diagnostic uses the verb for that relationship")
    public void validateSubsettingAccessibility(String relationshipType, String targetReference, String keyword, String verb) {
        // GIVEN two features in unrelated types with a relationship of the given type.
        // part def Base {
        //     attribute speed;
        // }
        // part def Derived {
        //     attribute speed <keyword> Base::speed;
        // }
        // <keyword> is the SysML token for relationshipType. targetReference stores Base::speed in the metamodel.
        RedefinitionModel model = this.createRedefinitionModel();
        model.local().getOwningType().getOwnedRelationship().removeIf(Subclassification.class::isInstance);
        model.local().getOwnedRelationship().remove(model.redefinition());
        EClass metaclass = (EClass) SysmlPackage.eINSTANCE.getEClassifier(relationshipType);
        Subsetting subsetting = (Subsetting) SysmlFactory.eINSTANCE.create(metaclass);
        subsetting.eSet(metaclass.getEStructuralFeature(targetReference), model.source());
        model.local().getOwnedRelationship().add(subsetting);
        if (metaclass == SysmlPackage.eINSTANCE.getSubsetting()) {
            subsetting.setSubsettingFeature(model.local());
        }
        SysONSysMLValidator validator = new SysONSysMLValidator(new SysONValidationRulesProvider());
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN the subsetting is validated without inheritance between the owning types.
        boolean valid = validator.validate(subsetting, diagnostics, Map.of());

        // THEN the accessibility diagnostic names both features with the verb associated with keyword.
        // CrossSubsetting has separate rules for connection ends, so only check the accessibility diagnostic.
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren())
                .filteredOn(diagnostic -> diagnostic.getSource().equals(SysMLValidationRule.validateSubsettingFeaturingTypes.ruleName()))
                .singleElement()
                .satisfies(diagnostic -> assertThat(diagnostic.getMessage()).isEqualTo(
                        "'Derived::speed' cannot %s 'Base::speed' because the target feature is inaccessible from the source feature's context. "
                                .formatted(verb) + "[memory:/redefinitions.sysml/Derived::speed::<%s#1>]".formatted(relationshipType)));
    }

    @Test
    @DisplayName("GIVEN both features of a redefinition share a featuring type, WHEN validating it, THEN the static warning includes the relationship path")
    public void validateRedefinitionWithTheSameFeaturingType() {
        // GIVEN an invalid redefinition between two attributes in the same part definition.
        // part def Base {
        //     attribute speed;
        //     attribute localSpeed :>> speed;
        // }
        RedefinitionModel model = this.createRedefinitionModel();
        model.local().setDeclaredName("localSpeed");
        model.source().getOwningType().getOwnedRelationship().add(model.local().getOwningRelationship());
        SysONSysMLValidator validator = new SysONSysMLValidator(new SysONValidationRulesProvider());
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN the rule checks the featuring types of the two attributes.
        boolean valid = validator.validate(model.redefinition(), diagnostics, Map.of());

        // THEN the static warning locates the anonymous relationship under Base::localSpeed.
        assertThat(valid).isFalse();
        assertThat(diagnostics.getChildren())
                .filteredOn(diagnostic -> diagnostic.getSource().equals(SysMLValidationRule.validateRedefinitionFeaturingTypes.ruleName()))
                .singleElement()
                .satisfies(diagnostic -> {
                    assertThat(diagnostic.getMessage()).contains("[memory:/redefinitions.sysml/Base::localSpeed::<Redefinition#1>]");
                    assertThat(diagnostic.getData()).singleElement().isSameAs(model.redefinition());
                });
    }

    @Test
    @DisplayName("GIVEN two attributes and a rule with no custom message, WHEN validating them, THEN generic diagnostics identify each attribute and later checks run")
    public void validateAbsentDiagnosticMessage() {
        // GIVEN two attributes in one document, a rule without a contextual message, and an independent rule.
        // attribute speed;
        // attribute mass;
        AttributeUsage feature = this.createFeature();
        AttributeUsage mass = SysmlFactory.eINSTANCE.createAttributeUsage();
        mass.setDeclaredName("mass");
        feature.eResource().getContents().add(mass);
        IValidationRule rule = new AbstractDynamicValidationRule(SysmlPackage.eINSTANCE.getAttributeUsage(), "violatedRule", "aql:false", Diagnostic.WARNING) {
            @Override
            public Optional<String> getMessage(String location, Element element, Function<Element, String> elementLabel) {
                return Optional.empty();
            }
        };
        SysONSysMLValidator validator = this.createValidator(rule, this.createRule("laterRule", "aql:false"));
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN the validator reports both violated rules for each attribute.
        boolean valid = validator.validate(feature, diagnostics, Map.of());
        boolean massValid = validator.validate(mass, diagnostics, Map.of());

        // THEN generic messages distinguish the attributes by path, retain their identities, and later checks run.
        assertThat(valid).isFalse();
        assertThat(massValid).isFalse();
        assertThat(diagnostics.getChildren()).extracting(Diagnostic::getSource).containsExactly("violatedRule", "laterRule", "violatedRule", "laterRule");
        Diagnostic fallback = diagnostics.getChildren().getFirst();
        assertThat(fallback.getData()).singleElement().isSameAs(feature);
        assertThat(fallback.getMessage()).isEqualTo("#violatedRule [memory:/validation.sysml/speed] Constraint on type 'sysml:AttributeUsage' is not respected.");
        Diagnostic massFallback = diagnostics.getChildren().get(2);
        assertThat(massFallback.getData()).singleElement().isSameAs(mass);
        assertThat(massFallback.getMessage()).isEqualTo("#violatedRule [memory:/validation.sysml/mass] Constraint on type 'sysml:AttributeUsage' is not respected.");
        assertThat(this.appender.list).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an anonymous local feature with an incomplete redefinition, WHEN validating it, THEN the path identifies the relationship")
    public void validateAnonymousRedefinitionOwner() {
        // GIVEN part def Derived { attribute :>> Base::speed; }, with the target cleared after creation.
        RedefinitionModel model = this.createRedefinitionModel();
        model.local().setDeclaredName(null);
        model.redefinition().setRedefinedFeature(null);
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN the local feature can no longer inherit a name from the missing target.
        boolean valid = this.createRedefinitionValidator().validate(model.redefinition(), diagnostics, Map.of());

        // THEN the diagnostic still selects the relation and identifies it by its stable ID.
        assertThat(valid)
                .isFalse();
        this.assertRedefinitionIntegrityDiagnostic(diagnostics, model.redefinition());
    }

    @Test
    @DisplayName("GIVEN a detached incomplete redefinition, WHEN validating it, THEN a diagnostic uses its ID without requiring a document or owner")
    public void validateDetachedIncompleteRedefinition() {
        // GIVEN a previously owned redefinition removed from containment, still missing its target.
        RedefinitionModel model = this.createRedefinitionModel();
        model.local().getOwnedRelationship().remove(model.redefinition());
        model.redefinition().setRedefinedFeature(null);
        BasicDiagnostic diagnostics = new BasicDiagnostic();

        // WHEN validating an isolated relationship, as can occur in service-level callers.
        boolean valid = this.createRedefinitionValidator().validate(model.redefinition(), diagnostics, Map.of());

        // THEN neither the absent resource nor absent owner prevents reporting the missing endpoint.
        assertThat(valid)
                .isFalse();
        assertThat(diagnostics.getChildren())
                .singleElement()
                .satisfies((Diagnostic diagnostic) -> {
                    assertThat(diagnostic.getSource())
                        .isEqualTo("validateRedefinitionRequiredFeatures");
                    assertThat(diagnostic.getData())
                        .isEqualTo(List.of(model.redefinition()));
                    assertThat(diagnostic.getMessage())
                        .isEqualTo(
                                "#validateRedefinitionRequiredFeatures·····[<no document>/<Redefinition#1>]‎·····Constraint on type 'sysml:Redefinition' is not respected: A redefinition requires both a redefining feature and a redefined feature. Select both features, or remove this incomplete relationship.");
                });
    }

    private void assertRedefinitionIntegrityDiagnostic(BasicDiagnostic diagnostics, Redefinition relation) {
        assertThat(diagnostics.getChildren())
                .singleElement()
                .satisfies((Diagnostic diagnostic) -> {
                    assertThat(diagnostic.getSource())
                        .isEqualTo("validateRedefinitionRequiredFeatures");
                    assertThat(diagnostic.getSeverity())
                        .isEqualTo(Diagnostic.ERROR);
                    assertThat(diagnostic.getData())
                        .isEqualTo(List.of(relation));
                    assertThat(diagnostic.getMessage())
                        .isEqualTo(
                                "#validateRedefinitionRequiredFeatures·····[memory:/redefinitions.sysml/Derived::<AttributeUsage#1>::<Redefinition#1>]‎·····Constraint on type 'sysml:Redefinition' is not respected: A redefinition requires both a redefining feature and a redefined feature. Select both features, or remove this incomplete relationship.");
                });
    }

    /**
     * Creates this model in an in-memory document with a stored redefinition.
     * <pre>
     * part def Base {
     *     attribute speed;
     * }
     * part def Derived :&gt; Base {
     *     attribute speed :&gt;&gt; Base::speed;
     * }
     * </pre>
     */
    private RedefinitionModel createRedefinitionModel() {
        ResourceSet resourceSet = new ResourceSetImpl();
        resourceSet.getPackageRegistry().put(SysmlPackage.eNS_URI, SysmlPackage.eINSTANCE);
        Resource resource = new JSONResourceFactory().createResource(URI.createURI("memory:/redefinitions.sysml"));
        resourceSet.getResources().add(resource);
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        base.setDeclaredName("Base");
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        derived.setDeclaredName("Derived");
        resource.getContents().addAll(List.of(base, derived));
        Subclassification specialization = SysmlFactory.eINSTANCE.createSubclassification();
        specialization.setSubclassifier(derived);
        specialization.setSuperclassifier(base);
        derived.getOwnedRelationship().add(specialization);
        AttributeUsage source = SysmlFactory.eINSTANCE.createAttributeUsage();
        source.setDeclaredName("speed");
        source.setElementId("source-feature");
        FeatureMembership sourceMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        base.getOwnedRelationship().add(sourceMembership);
        sourceMembership.getOwnedRelatedElement().add(source);
        AttributeUsage local = SysmlFactory.eINSTANCE.createAttributeUsage();
        local.setDeclaredName("speed");
        local.setElementId("local-feature");
        FeatureMembership localMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        derived.getOwnedRelationship().add(localMembership);
        localMembership.getOwnedRelatedElement().add(local);
        Redefinition relation = SysmlFactory.eINSTANCE.createRedefinition();
        relation.setElementId("local-redefinition");
        relation.setRedefiningFeature(local);
        relation.setRedefinedFeature(source);
        local.getOwnedRelationship().add(relation);
        return new RedefinitionModel(resource, local, source, relation, specialization);
    }

    private SysONSysMLValidator createRedefinitionValidator() {
        IValidationRulesProvider provider = mock(IValidationRulesProvider.class);
        when(provider.getAQLServiceClasses()).thenReturn(List.of());
        when(provider.getAQLServiceInstances()).thenReturn(List.of());
        when(provider.getEPackages()).thenReturn(List.of());
        doReturn(List.of(SysONValidationRule.validateRedefinitionRequiredFeatures)).when(provider).getValidationRules(SysmlPackage.eINSTANCE.getRedefinition());
        return new SysONSysMLValidator(provider);
    }

    /**
     * The owned Base/Derived features, their stored redefinition and the inheritance between their owning types.
     */
    private record RedefinitionModel(Resource resource, AttributeUsage local, AttributeUsage source, Redefinition redefinition, Subclassification specialization) {
    }

    private AttributeUsage createFeature() {
        AttributeUsage feature = SysmlFactory.eINSTANCE.createAttributeUsage();
        feature.setDeclaredName("speed");
        feature.setElementId("local-feature");
        Resource resource = new ResourceImpl(URI.createURI("memory:/validation.sysml"));
        resource.getContents().add(feature);
        return feature;
    }

    private IValidationRule createRule(String name, String expression) {
        return new ValidationRule(SysmlPackage.eINSTANCE.getAttributeUsage(), name, expression, "Test constraint.", Diagnostic.WARNING);
    }

    private SysONSysMLValidator createValidator(IValidationRule... rules) {
        IValidationRulesProvider provider = mock(IValidationRulesProvider.class);
        when(provider.getAQLServiceClasses()).thenReturn(List.of());
        when(provider.getAQLServiceInstances()).thenReturn(List.of());
        when(provider.getEPackages()).thenReturn(List.of());
        doReturn(List.of(rules)).when(provider).getValidationRules(SysmlPackage.eINSTANCE.getAttributeUsage());
        return new SysONSysMLValidator(provider);
    }
}
