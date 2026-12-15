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
package org.eclipse.syson.table.configurations.view.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.eclipse.sirius.components.emf.tables.CursorBasedNavigationServices;
import org.eclipse.sirius.components.interpreter.AQLInterpreter;
import org.eclipse.sirius.components.tables.descriptions.PaginatedData;
import org.eclipse.sirius.components.view.View;
import org.eclipse.sirius.components.view.form.FormDescription;
import org.eclipse.sirius.components.view.table.CellDescription;
import org.eclipse.sirius.components.view.table.TableDescription;
import org.eclipse.sirius.components.view.widget.tablewidget.TableWidgetDescription;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.AttributeDefinition;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.EnumerationDefinition;
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.NamespaceImport;
import org.eclipse.syson.sysml.OperatorExpression;
import org.eclipse.syson.sysml.ParameterMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReferenceUsage;
import org.eclipse.syson.sysml.Subclassification;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.VariantMembership;
import org.eclipse.syson.sysml.VisibilityKind;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.table.configurations.view.CTVFormViewDescriptionProvider;
import org.eclipse.syson.table.configurations.view.CTVJavaServiceProvider;
import org.eclipse.syson.table.configurations.view.CTVTableDescriptionProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks configurable feature paths and selected variants.
 * The SysML snippets use the Java variable names to identify otherwise unnamed fixture elements.
 * These minimal Java fixtures omit standard libraries and implicit relationships added by textual import.
 *
 * @author Jerome Gout
 */
public class CTVQueryServicesTest {

    private static final String ELECTRIC = "electric";
    private static final String MANUAL = "manual";
    private static final String MODE = "mode";
    private static final String NEXT = "NEXT";
    private final CTVQueryServices service = new CTVQueryServices();

    /**
     * Evaluates the example form's table rows on a definition with a configurable attribute using only the form's
     * semantic target. The widget returns its row without standalone pagination variables, and its services remain
     * available when a downstream application renames the form.
     */
    @Test
    @DisplayName("GIVEN a form with a configuration table widget, WHEN evaluating rows without pagination variables, THEN its configurable attribute is returned")
    public void evaluatesFormWidgetRowsWithoutPaginationVariables() {
        // GIVEN part def System { attribute count default = 1; } and a form embedding the configuration widget
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage count = this.addAttribute(definition, "count");
        this.addValue(count, 1, true);
        View view = new CTVFormViewDescriptionProvider().getRepresentationDescriptions().getFirst();
        FormDescription form = (FormDescription) view.getDescriptions().getFirst();
        form.setName("Downstream configuration form");
        TableWidgetDescription widget = (TableWidgetDescription) form.getPages().getFirst().getGroups().getFirst().getChildren().getFirst();
        AQLInterpreter interpreter = new AQLInterpreter(List.of(), List.of(this.service, new CursorBasedNavigationServices()), List.of(SysmlPackage.eINSTANCE));

        // WHEN evaluating the actual widget's row expression with only self
        PaginatedData rows = (PaginatedData) interpreter.evaluateExpression(Map.of("self", definition),
                widget.getRowDescription().getSemanticCandidatesExpression()).asObject().orElseThrow();

        // THEN the widget has one row and its configuration services are registered independently of the form's name
        assertThat(rows.rows()).containsExactly(new ContextualFeatureChain(definition, List.of(count)));
        assertThat(rows.totalRowCount()).isEqualTo(1);
        assertThat(rows.hasPreviousPage()).isFalse();
        assertThat(rows.hasNextPage()).isFalse();
        assertThat(new CTVJavaServiceProvider().getServiceClasses(view)).contains(CTVQueryServices.class);
    }

    /**
     * Collects the configuration rows for a part that renames an inherited fixed attribute without assigning a value.
     * The renamed attribute remains visible because it is declared locally, despite its inherited fixed value.
     */
    @Test
    @DisplayName("GIVEN a valueless local redefinition of a fixed attribute, WHEN collecting rows, THEN the local redefinition remains visible")
    public void includesLocalValuelessRedefinitionOfFixedAttribute() {
        // GIVEN a fixed attribute and a local redefinition that only renames it
        // part def Base { attribute fixed = 1; }
        // part context : Base { attribute renamed :>> fixed; }
        // Base and context are named here only to show the typing relationship.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage fixed = SysmlFactory.eINSTANCE.createAttributeUsage();
        fixed.setDeclaredName("fixed");
        this.addFeature(base, fixed);
        this.addValue(fixed, 1, false);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, base);
        AttributeUsage renamed = SysmlFactory.eINSTANCE.createAttributeUsage();
        renamed.setDeclaredName("renamed");
        this.addFeature(context, renamed);
        this.addRedefinition(renamed, fixed);

        // WHEN collecting the configuration rows for the part
        List<ContextualFeatureChain> rows = this.service.getConfigurableFeatureChains(context);

        // THEN the local redefinition remains visible even though its inherited value prevents inherited configuration
        assertThat(this.service.isConfigurableFeatureByInheritance(renamed)).isFalse();
        assertThat(rows).containsExactly(new ContextualFeatureChain(context, List.of(renamed)));
    }

    @Test
    @DisplayName("GIVEN a name containing a dot and a nested path, WHEN labeling rows, THEN escaped segments distinguish the paths")
    public void escapesFeatureChainSegments() {
        // GIVEN an inherited attribute named a.b and a local part a containing an attribute b
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage dottedAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        dottedAttribute.setDeclaredName("a.b");
        this.addFeature(definition, dottedAttribute);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, definition);
        PartUsage part = SysmlFactory.eINSTANCE.createPartUsage();
        part.setDeclaredName("a");
        this.addFeature(context, part);
        AttributeUsage nestedAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        nestedAttribute.setDeclaredName("b");
        this.addFeature(part, nestedAttribute);

        // WHEN collecting and labeling the feature chains
        List<String> labels = this.service.getConfigurableFeatureChains(context).stream()
                .map(this.service::getFeatureChainLabel).toList();

        // THEN only the inherited segment has a marker, and its dot is escaped
        assertThat(labels).containsExactly("^'a.b'", "a.b");
    }

    /**
     * Collects direct and nested declarations on a usage or definition. Fixed, default-valued and unassigned attributes
     * remain configurable, while an unrelated reference is excluded.
     *
     * <pre>
     * part def Context {
     *     attribute fixed = 4;
     *     part nestedPart {
     *         attribute nestedFixed = 5;
     *         attribute nestedConfigurable;
     *     }
     *     attribute defaultAttribute default = 1;
     *     ref reference;
     * }
     * </pre>
     *
     * The usage case places the same declarations directly inside {@code part context} instead of a definition.
     *
     * @param context
     *            the usage or definition owning the declarations
     */
    @ParameterizedTest
    @MethodSource("directAttributeContexts")
    @DisplayName("GIVEN direct and nested fixed declarations, WHEN collecting rows, THEN fixed, default-valued and unassigned attributes are included")
    public void includesFullyLocalFixedDeclarations(Type context) {
        // GIVEN fixed and configurable attributes declared directly and inside a nested part
        AttributeUsage fixed = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(context, fixed);
        this.addValue(fixed, 4, false);
        PartUsage nestedPart = SysmlFactory.eINSTANCE.createPartUsage();
        this.addFeature(context, nestedPart);
        AttributeUsage nestedFixed = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(nestedPart, nestedFixed);
        this.addValue(nestedFixed, 5, false);
        AttributeUsage nestedConfigurable = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(nestedPart, nestedConfigurable);
        AttributeUsage defaultAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(context, defaultAttribute);
        FeatureValue defaultValue = this.addValue(defaultAttribute, 1, true);
        this.addFeature(context, SysmlFactory.eINSTANCE.createReferenceUsage());

        // WHEN collecting the configurable rows
        List<ContextualFeatureChain> chains = this.service.getConfigurableFeatureChains(context);

        // THEN local attributes remain configurable regardless of their own value mode
        assertThat(chains).containsExactly(
                new ContextualFeatureChain(context, List.of(fixed)),
                new ContextualFeatureChain(context, List.of(nestedPart, nestedFixed)),
                new ContextualFeatureChain(context, List.of(nestedPart, nestedConfigurable)),
                new ContextualFeatureChain(context, List.of(defaultAttribute)));

        // WHEN replacing the direct attribute's default with a fixed value
        defaultValue.setIsDefault(false);
        ((LiteralInteger) defaultValue.getValue()).setValue(2);

        // THEN the now-fixed declaration keeps its position and its expression remains readable
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactlyElementsOf(chains);
        assertThat(this.service.getLocalFeatureChainValueLabel(chains.getLast())).isEqualTo("2");
    }

    /**
     * Replaces the default value of an attribute inside a local part with a fixed value. Its row remains visible
     * in its declaring context but is excluded from an occurrence inheriting the path.
     *
     * @param context
     *            the usage or definition owning the local part
     */
    @ParameterizedTest
    @MethodSource("directAttributeContexts")
    @DisplayName("GIVEN a fully local nested attribute, WHEN replacing its default with a fixed value, THEN its row remains visible only locally")
    public void keepsNestedAttributeAfterAssigningFixedValue(Type context) {
        // GIVEN part def Context {
        //     part component {
        //         attribute count default = 1;
        //     }
        // }
        // part inherited : Context;
        // The usage case owns the same declarations inside part context instead of a definition.
        context.setDeclaredName("Context");
        PartUsage component = SysmlFactory.eINSTANCE.createPartUsage();
        component.setDeclaredName("component");
        this.addFeature(context, component);
        AttributeUsage count = this.addAttribute(component, "count");
        FeatureValue value = this.addValue(count, 1, true);
        PartUsage inherited = SysmlFactory.eINSTANCE.createPartUsage();
        inherited.setDeclaredName("inherited");
        this.addTyping(inherited, context);
        ContextualFeatureChain chain = new ContextualFeatureChain(context, List.of(component, count));

        // WHEN collecting rows before changing the default value
        List<ContextualFeatureChain> initialRows = this.service.getConfigurableFeatureChains(context);

        // THEN the local and inherited paths are both available
        assertThat(initialRows).containsExactly(chain);
        assertThat(this.service.getLocalFeatureChainValueLabel(chain)).isEqualTo("1 (default)");
        assertThat(this.service.getConfigurableFeatureChains(inherited))
                .containsExactly(new ContextualFeatureChain(inherited, List.of(component, count)));

        // WHEN assigning a fixed value to the nested attribute
        value.setIsDefault(false);
        ((LiteralInteger) value.getValue()).setValue(2);

        // THEN the row remains local with value 2, but the inheriting occurrence cannot configure the fixed value
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(chain);
        assertThat(this.service.getLocalFeatureChainValueLabel(chain)).isEqualTo("2");
        assertThat(this.service.hasLocalExpression(chain)).isTrue();
        assertThat(this.service.getConfigurableFeatureChains(inherited)).isEmpty();
    }

    /**
     * Provides contexts in which attributes can be declared directly.
     *
     * @return a usage and a definition
     */
    private static Stream<Type> directAttributeContexts() {
        return Stream.of(SysmlFactory.eINSTANCE.createPartUsage(), SysmlFactory.eINSTANCE.createPartDefinition());
    }

    /**
     * Reads a directly owned enumeration attribute before and after replacing its default with a fixed value.
     * Both declarations remain visible in their original positions regardless of their own value modes.
     *
     * @param context the usage or definition owning the direct attribute
     */
    @ParameterizedTest
    @MethodSource("directAttributeContexts")
    @DisplayName("GIVEN a direct enumeration attribute, WHEN replacing its default with a fixed value, THEN both fixed enumeration declarations remain visible")
    public void keepsDirectEnumerationAttributeAfterAssigningFixedValue(Type context) {
        // GIVEN enum def Modes { enum manual; enum automatic; }
        // part def Context { attribute mode : Modes default = Modes::manual;
        //     part nested { attribute fixed : Modes = Modes::manual; } }
        // The usage case owns the same declarations directly in a part instead of a definition.
        EnumerationDefinition modes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        EnumerationUsage manual = this.addEnumerationValue(modes, MANUAL);
        EnumerationUsage automatic = this.addEnumerationValue(modes, "automatic");
        AttributeUsage mode = this.addAttribute(context, MODE);
        this.addTyping(mode, modes);
        FeatureValue value = this.addValue(mode, this.referenceTo(manual), true);
        PartUsage nested = SysmlFactory.eINSTANCE.createPartUsage();
        this.addFeature(context, nested);
        AttributeUsage nestedFixed = this.addAttribute(nested, "fixed");
        this.addTyping(nestedFixed, modes);
        this.addValue(nestedFixed, this.referenceTo(manual), false);

        // WHEN collecting rows with the default value
        List<ContextualFeatureChain> initialRows = this.service.getConfigurableFeatureChains(context);

        // THEN the default-valued and fixed enumeration attributes are both displayed
        assertThat(initialRows).containsExactly(new ContextualFeatureChain(context, List.of(mode)),
                new ContextualFeatureChain(context, List.of(nested, nestedFixed)));
        assertThat(this.service.getLocalFeatureChainValueLabel(initialRows.getFirst())).isEqualTo("manual (default)");

        // WHEN assigning a fixed enumeration value to the same attribute
        value.setIsDefault(false);
        value.getOwnedRelatedElement().clear();
        value.getOwnedRelatedElement().add(this.referenceTo(automatic));
        List<ContextualFeatureChain> updatedRows = this.service.getConfigurableFeatureChains(context);

        // THEN both fixed enumeration declarations keep their positions and the assigned value is preserved
        assertThat(updatedRows).containsExactlyElementsOf(initialRows);
        assertThat(this.service.getLocalFeatureChainValueLabel(initialRows.getFirst())).isEqualTo("automatic");
    }

    /**
     * Verifies that terminal filtering excludes inherited fixed attributes and ordinary parts without pruning
     * their configurable descendants.
     *
     * <pre>
     * part def Definition {
     *     attribute defaultAttribute default = 2;
     *     attribute fixedAttribute = 4;
     *     part nestedPart {
     *         attribute nestedAttribute;
     *     }
     * }
     * part context : Definition;
     * </pre>
     */
    @Test
    @DisplayName("GIVEN inherited attribute declarations, WHEN collecting configurable chains, THEN fixed values are excluded without pruning configurable descendants")
    public void filtersPartsAndFixedInheritedAttributesWithoutPruningTheirChildren() {
        // GIVEN enum def Modes {
        //     enum manual;
        // }
        // part def Definition {
        //     attribute defaultAttribute default = 2;
        //     attribute fixedAttribute = 4;
        //     attribute fixedEnumeration : Modes = Modes::manual;
        //     part nestedPart {
        //         attribute nestedAttribute;
        //     }
        // }
        // part context : Definition;
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("Definition");
        AttributeUsage defaultAttribute = this.addAttribute(definition, "defaultAttribute");
        this.addValue(defaultAttribute, 2, true);
        AttributeUsage fixedAttribute = this.addAttribute(definition, "fixedAttribute");
        this.addValue(fixedAttribute, 4, false);

        EnumerationDefinition modes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        modes.setDeclaredName("Modes");
        EnumerationUsage manual = this.addEnumerationValue(modes, MANUAL);
        AttributeUsage fixedEnumeration = this.addAttribute(definition, "fixedEnumeration");
        this.addTyping(fixedEnumeration, modes);
        this.addValue(fixedEnumeration, this.referenceTo(manual), false);

        // The ordinary part is not configurable itself, but its attribute without a value must remain reachable.
        PartUsage nestedPart = SysmlFactory.eINSTANCE.createPartUsage();
        nestedPart.setDeclaredName("nestedPart");
        this.addFeature(definition, nestedPart);
        AttributeUsage nestedAttribute = this.addAttribute(nestedPart, "nestedAttribute");

        // Access inherited features through a usage rather than querying their owning definition directly.
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        context.setDeclaredName("context");
        this.addTyping(context, definition);

        // WHEN collecting rows from the inheriting context
        List<ContextualFeatureChain> rows = this.service.getConfigurableFeatureChains(context);

        // THEN fixed scalar and enumeration values are excluded, while the nested unassigned attribute remains reachable
        assertThat(rows).containsExactly(
                new ContextualFeatureChain(context, List.of(defaultAttribute)),
                new ContextualFeatureChain(context, List.of(nestedPart, nestedAttribute)));
        assertThat(this.service.isConfigurableFeatureByInheritance(nestedPart)).isFalse();
    }

    @Test
    @DisplayName("GIVEN a reference variation, WHEN collecting its own and inherited rows, THEN the variation is configurable")
    public void includesReferenceVariations() {
        // GIVEN a reference variation owned by a definition
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        ReferenceUsage variation = SysmlFactory.eINSTANCE.createReferenceUsage();
        variation.setDeclaredName("choice");
        variation.setIsVariation(true);
        this.addFeature(definition, variation);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, definition);

        // WHEN evaluating the variation and collecting rows from both contexts
        boolean configurable = this.service.isConfigurableFeatureByInheritance(variation);
        List<ContextualFeatureChain> localChains = this.service.getConfigurableFeatureChains(definition);
        List<ContextualFeatureChain> inheritedChains = this.service.getConfigurableFeatureChains(context);

        // THEN neither the declaration nor its inherited row is omitted
        assertThat(configurable).isTrue();
        assertThat(localChains).containsExactly(new ContextualFeatureChain(definition, List.of(variation)));
        assertThat(inheritedChains).containsExactly(new ContextualFeatureChain(context, List.of(variation)));
    }

    /**
     * Verifies that an attribute redefinition remains visible in its local context before and after removing Default
     * from its value. Both explicit attribute syntax and shorthand syntax must retain the local replacement identity.
     * Once fixed, the value must not be configurable from another context inheriting the replacement.
     *
     * <pre>
     * part def Definition {
     *     attribute attribute default = 1;
     * }
     * part context : Definition {
     *     attribute :>> attribute;
     * }
     * </pre>
     *
     * The shorthand case replaces {@code attribute :>> attribute;} with {@code :>> attribute;}, creating a
     * ReferenceUsage. The test assigns a default value of 2, removes its default flag and creates an inheriting context.
     *
     * @param shorthand
     *            true for a {@link ReferenceUsage} replacement, false for an {@link AttributeUsage} replacement
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisplayName("GIVEN an attribute redefinition, WHEN removing Default from its local value, THEN explicit and shorthand overrides remain visible")
    public void keepsLocalAttributeOverridesVisible(boolean shorthand) {
        // GIVEN part def Definition {
        //     attribute attribute default = 1;
        // }
        // part context : Definition {
        //     attribute :>> attribute;
        // }
        // When shorthand is true, the last declaration is ':>> attribute;' (a ReferenceUsage).
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("Definition");
        AttributeUsage attribute = this.addAttribute(definition, "attribute");
        this.addValue(attribute, 1, true);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        context.setDeclaredName("context");
        this.addTyping(context, definition);
        Feature localAttribute;
        if (shorthand) {
            localAttribute = SysmlFactory.eINSTANCE.createReferenceUsage();
        } else {
            localAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        }
        this.addFeature(context, localAttribute);
        this.addRedefinition(localAttribute, attribute);
        ContextualFeatureChain expectedChain = new ContextualFeatureChain(context, List.of(localAttribute));

        // WHEN collecting rows before assigning a local value
        // THEN the local redefinition is configurable with the inherited default
        assertThat(this.service.isConfigurableFeatureByInheritance(localAttribute)).isTrue();
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(expectedChain);

        // WHEN assigning a local default value
        FeatureValue localValue = this.addValue(localAttribute, 2, true);

        // THEN its row remains available
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(expectedChain);

        // WHEN removing Default from the local value
        localValue.setIsDefault(false);

        // THEN the local redefinition stays visible even though its effective value is fixed
        assertThat(this.service.isConfigurableFeatureByInheritance(localAttribute)).isFalse();
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(expectedChain);

        // WHEN another context inherits the fixed configuration: part inheritingContext : context;
        PartUsage inheritingContext = SysmlFactory.eINSTANCE.createPartUsage();
        inheritingContext.setDeclaredName("inheritingContext");
        this.addTyping(inheritingContext, context);
        // THEN the fixed replacement hides the inherited row despite the original attribute's default value of 1
        assertThat(this.service.getConfigurableFeatureChains(inheritingContext)).isEmpty();
    }

    /**
     * Collects an inherited short-named attribute, an inherited unnamed attribute and a local named attribute.
     * Labels use fallback names while the rows retain their declaration order.
     */
    @Test
    @DisplayName("GIVEN short names and unnamed features, WHEN collecting rows, THEN fallback labels retain declaration order")
    public void labelsShortNamesAndUnnamedFeaturesInDeclarationOrder() {
        // GIVEN an inherited short name, an unnamed attribute and a local named attribute
        // part def Base { attribute <zebra>; attribute; }
        // part context : Base { attribute alpha; }
        // Base and context name the otherwise unnamed fixture types.
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage shortNamedAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        shortNamedAttribute.setDeclaredShortName("zebra");
        this.addFeature(definition, shortNamedAttribute);
        AttributeUsage unnamedAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(definition, unnamedAttribute);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, definition);
        AttributeUsage localAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        localAttribute.setDeclaredName("alpha");
        this.addFeature(context, localAttribute);

        // WHEN collecting and labeling the feature chains
        List<String> labels = this.service.getConfigurableFeatureChains(context).stream()
                .map(this.service::getFeatureChainLabel).toList();

        // THEN fallback names label the rows without changing declaration order
        assertThat(labels).containsExactly("^zebra", "^<unnamed>", "alpha");
    }

    /**
     * Verifies that two successive shorthand redefinitions preserve the configurability of an attribute without a
     * value and an occurrence or reference variation. Although both local replacements are ReferenceUsages, the rows
     * must retain their identities and recognize the kinds of the original declarations through the intermediate replacements.
     *
     * <pre>
     * part def Definition {
     *     attribute attribute;
     *     variation part variation;
     * }
     * part intermediate : Definition {
     *     :>> attribute;
     *     :>> variation;
     * }
     * part context : intermediate {
     *     :>> attribute;
     *     :>> variation;
     * }
     * </pre>
     *
     * @param referenceVariation
     *            true for a {@link ReferenceUsage} variation, false for a {@link PartUsage} variation
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisplayName("GIVEN transitive shorthand redefinitions of an attribute and a variation, WHEN collecting rows, THEN their effective kinds are recognized")
    public void recognizesTransitiveShorthandRedefinitions(boolean referenceVariation) {
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(definition, attribute);
        Usage variation;
        if (referenceVariation) {
            variation = SysmlFactory.eINSTANCE.createReferenceUsage();
        } else {
            variation = SysmlFactory.eINSTANCE.createPartUsage();
        }
        variation.setIsVariation(true);
        this.addFeature(definition, variation);
        PartUsage intermediate = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(intermediate, definition);
        ReferenceUsage intermediateAttribute = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(intermediate, intermediateAttribute);
        this.addRedefinition(intermediateAttribute, attribute);
        ReferenceUsage intermediateVariation = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(intermediate, intermediateVariation);
        this.addRedefinition(intermediateVariation, variation);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, intermediate);
        ReferenceUsage localAttribute = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(context, localAttribute);
        this.addRedefinition(localAttribute, intermediateAttribute);
        ReferenceUsage localVariation = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(context, localVariation);
        this.addRedefinition(localVariation, intermediateVariation);

        assertThat(this.service.isConfigurableFeatureByInheritance(localAttribute)).isTrue();
        assertThat(this.service.isConfigurableFeatureByInheritance(localVariation)).isTrue();
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(localAttribute)),
                new ContextualFeatureChain(context, List.of(localVariation)));
    }

    /**
     * Verifies that configurable paths follow variant selection while keeping the inherited common attribute visible
     * exactly once. Without local attribute overrides, the initial and deselected states must expose two paths;
     * selecting variant1 must expose three paths, and selecting variant2 must expose four. Once attribute1 is redefined
     * locally and assigned 10, its local path is hidden when its variant is inactive or no variant is selected.
     *
     * <pre>
     * part def AbstractVariant {
     *     attribute commonAttribute default = 1;
     * }
     * part def Definition {
     *     variation part variation : AbstractVariant {
     *         variant part variant1 : AbstractVariant {
     *             attribute attribute1;
     *         }
     *         variant part variant2 : AbstractVariant {
     *             attribute attribute21;
     *             attribute attribute22;
     *         }
     *     }
     * }
     * part context : Definition;
     * </pre>
     *
     * The text describes the initial structure. Subsequent Java mutations redefine variation locally and select a
     * variant by subsetting it, for example {@code :>> variation :> Definition::variation::variant1;}. The test changes
     * and removes this subsetting before reselecting variant1, redefining attribute1 locally, and assigning 10.
     * The selection relationship belongs to the local variation.
     */
    @Test
    @DisplayName("GIVEN a variation, WHEN changing variant selection, THEN only applicable parameters remain visible")
    public void showsOnlySelectedVariantAttributesAndKeepsCommonAttributesVisibleOnce() {
        // GIVEN a variation and a shared inherited default (1), before creating either variant
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        PartUsage variation = SysmlFactory.eINSTANCE.createPartUsage();
        variation.setIsVariation(true);
        this.addFeature(definition, variation);
        PartDefinition abstractVariant = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage commonAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(abstractVariant, commonAttribute);
        this.addValue(commonAttribute, 1, true);
        this.addTyping(variation, abstractVariant);
        // Both variants inherit the same commonAttribute object and own distinct configurable attributes.
        PartUsage variant1 = this.addVariant(variation);
        this.addTyping(variant1, abstractVariant);
        AttributeUsage attribute1 = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(variant1, attribute1);
        PartUsage variant2 = this.addVariant(variation);
        this.addTyping(variant2, abstractVariant);
        AttributeUsage attribute21 = SysmlFactory.eINSTANCE.createAttributeUsage();
        AttributeUsage attribute22 = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(variant2, attribute21);
        this.addFeature(variant2, attribute22);
        // Initially context inherits variation without a local redefinition or a selected variant.
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, definition);
        // WHEN collecting paths without a selected variant, THEN only the variation and its common attribute are visible
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(variation)),
                new ContextualFeatureChain(context, List.of(variation, commonAttribute)));

        // Create a local variation in context while retaining the inherited variant and common-attribute identities.
        PartUsage localVariation = SysmlFactory.eINSTANCE.createPartUsage();
        this.addFeature(context, localVariation);
        this.addRedefinition(localVariation, variation);
        // WHEN selecting variant1 through :> so localVariation inherits its attributes. A FeatureValue reference does not
        // specialize localVariation and would leave attribute1 inaccessible to both traversal and redefinition.
        Subsetting selection = SysmlFactory.eINSTANCE.createSubsetting();
        localVariation.getOwnedRelationship().add(selection);
        selection.setSubsettingFeature(localVariation);
        selection.setSubsettedFeature(variant1);

        // THEN the third path ends at the original attribute1, not an attribute of variant2.
        // The first segment is now localVariation, and the original commonAttribute must still occur exactly once.
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(localVariation)),
                new ContextualFeatureChain(context, List.of(localVariation, commonAttribute)),
                new ContextualFeatureChain(context, List.of(localVariation, attribute1)));

        // WHEN switching selection before creating any local attribute override
        selection.setSubsettedFeature(variant2);
        // THEN the common attribute precedes variant2's attributes in declaration order
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(localVariation)),
                new ContextualFeatureChain(context, List.of(localVariation, commonAttribute)),
                new ContextualFeatureChain(context, List.of(localVariation, attribute21)),
                new ContextualFeatureChain(context, List.of(localVariation, attribute22)));

        // WHEN removing the selection while keeping the local variation redefinition in the model
        localVariation.getOwnedRelationship().remove(selection);
        // THEN variant-specific paths disappear and the variation and common attribute remain visible
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(localVariation)),
                new ContextualFeatureChain(context, List.of(localVariation, commonAttribute)));
        assertThat(variation.getOwnedRelationship()).doesNotContain(selection);

        // WHEN reselecting variant1, redefining its attribute1 path locally and assigning a fixed value of 10
        localVariation.getOwnedRelationship().add(selection);
        selection.setSubsettedFeature(variant1);
        AttributeUsage localAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(localVariation, localAttribute);
        this.addRedefinition(localAttribute, attribute1);
        assertThat(localAttribute).isNotSameAs(attribute1);
        assertThat(localAttribute.getOwnedRedefinition()).singleElement()
                .satisfies(redefinition -> assertThat(redefinition.getRedefinedFeature()).isSameAs(attribute1));
        this.addValue(localAttribute, 10, false);
        // THEN the redefinition retains attribute1's position after the common attribute
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(localVariation)),
                new ContextualFeatureChain(context, List.of(localVariation, commonAttribute)),
                new ContextualFeatureChain(context, List.of(localVariation, localAttribute)));

        // WHEN switching variants while retaining the explicit local attribute assigned 10
        selection.setSubsettedFeature(variant2);
        // THEN only variant2's attributes are visible, while the saved override remains in the model
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(localVariation)),
                new ContextualFeatureChain(context, List.of(localVariation, commonAttribute)),
                new ContextualFeatureChain(context, List.of(localVariation, attribute21)),
                new ContextualFeatureChain(context, List.of(localVariation, attribute22)));

        // WHEN removing the variant selection again
        localVariation.getOwnedRelationship().remove(selection);
        // THEN only the variation and common parameter are visible without an active variant
        assertThat(this.service.getConfigurableFeatureChains(context)).containsExactly(
                new ContextualFeatureChain(context, List.of(localVariation)),
                new ContextualFeatureChain(context, List.of(localVariation, commonAttribute)));

    }

    /**
     * Pages through twelve attributes and assigns a default value to the cursor attribute without losing the page.
     * Removing that attribute then returns the first page with an updated total and a next page.
     */
    @Test
    @DisplayName("GIVEN a second page, WHEN its direct cursor receives a default then is removed, THEN the page is preserved until removal")
    public void returnsFirstPageWhenPaginationCursorDisappears() {
        // GIVEN a definition with twelve configurable attributes and a page size of ten
        // part def Example {
        //     attribute a01; attribute a02; attribute a03; attribute a04; attribute a05; attribute a06;
        //     attribute a07; attribute a08; attribute a09; attribute a10; attribute a11; attribute a12;
        // }
        // Example is named here only to identify the definition in the snippet.
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        List<String> names = List.of("a01", "a02", "a03", "a04", "a05", "a06", "a07", "a08", "a09", "a10", "a11", "a12");
        for (String name : names) {
            AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
            attribute.setDeclaredName(name);
            this.addFeature(definition, attribute);
        }
        int pageSize = 10;
        TableDescription table = (TableDescription) new CTVTableDescriptionProvider().create(colorName -> null);
        String rowsExpression = table.getRowDescription().getSemanticCandidatesExpression();
        AQLInterpreter interpreter = new AQLInterpreter(List.of(), List.of(this.service, new CursorBasedNavigationServices()), List.of(SysmlPackage.eINSTANCE));
        Map<String, Object> variables = new HashMap<>(Map.of("self", definition, "globalFilterData", "", "direction", NEXT, "size", pageSize));
        variables.put("cursor", null);
        PaginatedData firstPage = (PaginatedData) interpreter.evaluateExpression(variables, rowsExpression).asObject().orElseThrow();
        ContextualFeatureChain cursor = (ContextualFeatureChain) firstPage.rows().getLast();

        // WHEN navigating forward using the last row of the first page
        variables.put("cursor", cursor);
        PaginatedData secondPage = (PaginatedData) interpreter.evaluateExpression(variables, rowsExpression).asObject().orElseThrow();

        // THEN the two remaining attributes are on the second page
        assertThat(secondPage.rows()).hasSize(2);
        assertThat(secondPage.hasPreviousPage()).isTrue();

        // WHEN the cursor attribute receives a default and the second page is refreshed with the same cursor
        this.addValue(cursor.features().getLast(), 1, true);

        // THEN the same second page and total are retained
        PaginatedData updatedPage = (PaginatedData) interpreter.evaluateExpression(variables, rowsExpression).asObject().orElseThrow();
        assertThat(updatedPage.rows()).containsExactlyElementsOf(secondPage.rows());
        assertThat(updatedPage.totalRowCount()).isEqualTo(12);
        assertThat(updatedPage.hasPreviousPage()).isTrue();

        // WHEN the cursor attribute is removed and the table is refreshed
        definition.getOwnedRelationship().remove(cursor.features().getLast().getOwningRelationship());
        PaginatedData refreshedPage = (PaginatedData) interpreter.evaluateExpression(variables, rowsExpression).asObject().orElseThrow();

        // THEN the first page is shown again, with a11 replacing a10 and one more row on the next page
        assertThat(refreshedPage.rows()).hasSize(pageSize);
        assertThat(refreshedPage.rows().subList(0, pageSize - 1)).isEqualTo(firstPage.rows().subList(0, pageSize - 1));
        assertThat(refreshedPage.rows().getLast()).isEqualTo(secondPage.rows().getFirst());
        assertThat(refreshedPage.totalRowCount()).isEqualTo(11);
        assertThat(refreshedPage.hasPreviousPage()).isFalse();
        assertThat(refreshedPage.hasNextPage()).isTrue();
    }

    /**
     * Searches the displayed label of an inherited attribute beyond the first unfiltered page. The matching row is
     * returned on the first filtered page, and the total and navigation reflect the filtered results.
     */
    @Test
    @DisplayName("GIVEN a matching label beyond the first page, WHEN searching for it, THEN it is the only result")
    public void searchesDisplayedLabelsBeforePagination() {
        // GIVEN ten inherited attributes followed by an inherited attribute labeled ^speed
        // part def Base {
        //     attribute a01; attribute a02; attribute a03; attribute a04; attribute a05;
        //     attribute a06; attribute a07; attribute a08; attribute a09; attribute a10;
        //     attribute speed;
        // }
        // part context : Base;
        // Base and context are named here only to show the typing relationship.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        for (String name : List.of("a01", "a02", "a03", "a04", "a05", "a06", "a07", "a08", "a09", "a10")) {
            this.addAttribute(base, name);
        }
        AttributeUsage speed = this.addAttribute(base, "speed");
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, base);
        TableDescription table = (TableDescription) new CTVTableDescriptionProvider().create(colorName -> null);
        String rowsExpression = table.getRowDescription().getSemanticCandidatesExpression();
        AQLInterpreter interpreter = new AQLInterpreter(List.of(), List.of(this.service), List.of(SysmlPackage.eINSTANCE));
        Map<String, Object> variables = new HashMap<>(Map.of("self", context, "globalFilterData", "", "direction", NEXT, "size", 10));
        variables.put("cursor", null);
        PaginatedData unfilteredPage = (PaginatedData) interpreter.evaluateExpression(variables, rowsExpression).asObject().orElseThrow();
        ContextualFeatureChain matchingRow = new ContextualFeatureChain(context, List.of(speed));
        assertThat(unfilteredPage.rows()).hasSize(10).doesNotContain(matchingRow);
        assertThat(unfilteredPage.hasNextPage()).isTrue();

        // WHEN searching for the displayed inheritance marker and the start of the attribute name
        variables.put("globalFilterData", "^spe");
        PaginatedData filteredPage = (PaginatedData) interpreter.evaluateExpression(variables, rowsExpression).asObject().orElseThrow();

        // THEN the only result is the inherited attribute, with no other pages to navigate
        assertThat(filteredPage.rows()).containsExactly(matchingRow);
        assertThat(filteredPage.totalRowCount()).isEqualTo(1);
        assertThat(filteredPage.hasPreviousPage()).isFalse();
        assertThat(filteredPage.hasNextPage()).isFalse();
    }

    /**
     * Collects an inherited attribute named zebra and a local attribute named alpha.
     * The inherited declaration precedes the local declaration regardless of their names.
     */
    @Test
    @DisplayName("GIVEN local and inherited attributes, WHEN collecting configurable chains, THEN inherited declarations precede local declarations")
    public void keepsDeclarationOrderRegardlessOfFeatureNames() {
        // GIVEN an inherited zebra attribute followed by a local alpha attribute
        // part def Base { attribute zebra; }
        // part context : Base { attribute alpha; }
        // Base and context name the otherwise unnamed fixture types.
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage inheritedAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        inheritedAttribute.setDeclaredName("zebra");
        this.addFeature(definition, inheritedAttribute);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, definition);
        AttributeUsage localAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        localAttribute.setDeclaredName("alpha");
        this.addFeature(context, localAttribute);

        // WHEN collecting the configurable feature chains
        List<ContextualFeatureChain> chains = this.service.getConfigurableFeatureChains(context);

        // THEN inherited declarations precede local declarations even when alphabetical order differs
        assertThat(chains).containsExactly(
                new ContextualFeatureChain(context, List.of(inheritedAttribute)),
                new ContextualFeatureChain(context, List.of(localAttribute)));
    }

    /**
     * Redefines the middle attribute of an inherited sequence, optionally renaming it. The original slot is kept
     * and unrelated local declarations follow the inherited rows in their declaration order.
     */
    @ParameterizedTest
    @ValueSource(strings = { "b", "renamed" })
    @DisplayName("GIVEN three inherited attributes, WHEN redefining the middle attribute, THEN its row stays between its neighbors")
    public void keepsPositionOfRedefinedAttribute(String localName) {
        // GIVEN three inherited attributes and two local declarations
        // part def Base { attribute a; attribute b; attribute c; }
        // part occurrence : Base { attribute z; attribute d; }
        // Base and occurrence name the otherwise anonymous contexts in the snippet.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(base, "a");
        AttributeUsage middle = this.addAttribute(base, "b");
        this.addAttribute(base, "c");
        PartUsage occurrence = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(occurrence, base);
        this.addAttribute(occurrence, "z");
        this.addAttribute(occurrence, "d");
        assertThat(this.getAllRows(occurrence)).extracting(this.service::getFeatureChainLabel).containsExactly("^a", "^b", "^c", "z", "d");

        // WHEN configuring the middle attribute and giving the redefinition a declared name
        FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(occurrence, List.of(middle));
        assertThat(result.isSuccess()).isTrue();
        result.chain().getLast().setDeclaredName(localName);
        this.addValue(result.chain().getLast(), 42, false);

        // THEN the local row takes its inherited position independently of its new label
        assertThat(this.getAllRows(occurrence)).extracting(this.service::getFeatureChainLabel).containsExactly("^a", localName, "^c", "z", "d");
    }

    /**
     * Redefines both segments of an inherited feature chain. The new parent branch and the configured leaf
     * retain their positions among their respective siblings.
     */
    @Test
    @DisplayName("GIVEN an inherited part with three attributes, WHEN configuring its middle attribute, THEN both segments keep their positions")
    public void keepsPositionOfRedefinedNestedAttribute() {
        // GIVEN a nested feature between two root attributes, with three attributes of its own
        // part def Child { attribute x; attribute y; attribute z; }
        // part def Base { attribute a; part child : Child; attribute b; }
        // part occurrence : Base;
        // Child, Base and occurrence name the otherwise anonymous contexts in the snippet.
        PartDefinition childType = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(childType, "x");
        AttributeUsage middle = this.addAttribute(childType, "y");
        this.addAttribute(childType, "z");
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(base, "a");
        PartUsage child = SysmlFactory.eINSTANCE.createPartUsage();
        child.setDeclaredName("child");
        this.addFeature(base, child);
        this.addTyping(child, childType);
        this.addAttribute(base, "b");
        PartUsage occurrence = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(occurrence, base);
        assertThat(this.getAllRows(occurrence)).extracting(this.service::getFeatureChainLabel)
                .containsExactly("^a", "^child.^x", "^child.^y", "^child.^z", "^b");

        // WHEN configuring the inherited chain, creating local redefinitions of the part and its middle attribute
        FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(occurrence, List.of(child, middle));
        assertThat(result.isSuccess()).isTrue();
        this.addValue(result.chain().getLast(), 42, false);

        // THEN the redefined branch and row stay in place as their inheritance markers change
        assertThat(this.getAllRows(occurrence)).extracting(this.service::getFeatureChainLabel)
                .containsExactly("^a", "child.^x", "child.y", "child.^z", "^b");
    }

    /**
     * Redefines sources from both branches of a diamond in reverse order. The merged row appears once at
     * its earliest source position, and the shared ancestor's row appears once.
     */
    @Test
    @DisplayName("GIVEN two branches of a diamond, WHEN one feature redefines both sources, THEN it takes the earliest source position once")
    public void usesEarliestSourcePositionInDiamond() {
        // GIVEN a shared ancestor and two inherited branches with separate configurable attributes
        // part def Base { attribute head; }
        // part def Left :> Base { attribute left; attribute between; }
        // part def Right :> Base { attribute right; attribute tail; }
        // part def Derived :> Left, Right;
        // Definition names identify the otherwise anonymous contexts in the snippet.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(base, "head");
        PartDefinition left = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(left, base);
        AttributeUsage leftAttribute = this.addAttribute(left, "left");
        this.addAttribute(left, "between");
        PartDefinition right = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(right, base);
        AttributeUsage rightAttribute = this.addAttribute(right, "right");
        this.addAttribute(right, "tail");
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(derived, left);
        this.addSuperclass(derived, right);
        assertThat(this.getAllRows(derived)).extracting(this.service::getFeatureChainLabel).containsExactly("^head", "^left", "^between", "^right", "^tail");

        // WHEN one local attribute redefines both sources, listing the later source first
        AttributeUsage merged = this.addAttribute(derived, "merged");
        this.addRedefinition(merged, rightAttribute);
        this.addRedefinition(merged, leftAttribute);

        // THEN the merged row replaces the earlier source and the other rows retain their relative order
        assertThat(this.getAllRows(derived)).extracting(this.service::getFeatureChainLabel).containsExactly("^head", "merged", "^between", "^tail");
    }

    /**
     * Redefines the second of two attributes that both redefine a shared ancestor. The transitive redefinition
     * keeps its position after the other branch even though effective memberships list the new local feature first.
     */
    @Test
    @DisplayName("GIVEN two branches redefining the same attribute, WHEN configuring the second branch, THEN its row stays after the first")
    public void preservesOrderAmongRedefinitionsOfTheSameSource() {
        // GIVEN two inherited redefinitions of the same declaration
        // part def Base { attribute shared; }
        // part def Left :> Base { attribute left :>> shared; }
        // part def Right :> Base { attribute right :>> shared; }
        // part def Derived :> Left, Right;
        // Definition names identify the otherwise anonymous contexts in the snippet.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage shared = this.addAttribute(base, "shared");
        PartDefinition left = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(left, base);
        this.addRedefinition(this.addAttribute(left, "left"), shared);
        PartDefinition right = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(right, base);
        AttributeUsage rightAttribute = this.addAttribute(right, "right");
        this.addRedefinition(rightAttribute, shared);
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(derived, left);
        this.addSuperclass(derived, right);
        assertThat(this.getAllRows(derived)).extracting(this.service::getFeatureChainLabel).containsExactly("^left", "^right");

        // WHEN introducing a local redefinition of the second inherited attribute
        AttributeUsage configured = this.addAttribute(derived, "configured");
        this.addRedefinition(configured, rightAttribute);

        // THEN the transitive redefinition remains after the other inherited redefinition
        assertThat(this.getAllRows(derived)).extracting(this.service::getFeatureChainLabel).containsExactly("^left", "configured");
    }

    /**
     * Collects declaration positions through an import or a conjugation on an ancestor. A local replacement of the
     * middle attribute must stay between its inherited neighbors in both cases.
     *
     * @param conjugated
     *            whether the ancestor conjugates the source instead of importing it
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisplayName("GIVEN imported or conjugated ancestor declarations, WHEN ordering a local replacement, THEN it retains the source position")
    public void preservesDeclarationPositionsThroughImportsAndConjugation(boolean conjugated) {
        // GIVEN three source attributes exposed by an ancestor through an import or a conjugation
        // part def Source { attribute a; attribute b; attribute c; }
        // part def Base { public import Source::*; }
        // part def Derived :> Base { attribute replacement :>> b; }
        // The conjugated case replaces Base's import with a conjugation of Source.
        // Source, Base and Derived identify the otherwise anonymous contexts in the Java fixture.
        PartDefinition source = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage first = this.addAttribute(source, "a");
        AttributeUsage middle = this.addAttribute(source, "b");
        AttributeUsage last = this.addAttribute(source, "c");
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        if (conjugated) {
            Conjugation conjugation = SysmlFactory.eINSTANCE.createConjugation();
            base.getOwnedRelationship().add(conjugation);
            conjugation.setOriginalType(source);
            conjugation.setConjugatedType(base);
        } else {
            NamespaceImport namespaceImport = SysmlFactory.eINSTANCE.createNamespaceImport();
            base.getOwnedRelationship().add(namespaceImport);
            namespaceImport.setImportedNamespace(source);
        }
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(derived, base);
        AttributeUsage replacement = this.addAttribute(derived, "replacement");
        this.addRedefinition(replacement, middle);
        List<FeatureMembership> effectiveMemberships = List.of((FeatureMembership) replacement.getOwningMembership(),
                (FeatureMembership) first.getOwningMembership(), (FeatureMembership) last.getOwningMembership());

        // WHEN ordering effective memberships, initially placing the local replacement before inherited siblings
        List<FeatureMembership> ordered = new CTVFeatureMembershipOrder().order(derived, effectiveMemberships);

        // THEN the replacement occupies its source's position between its inherited neighbors
        assertThat(ordered).extracting(FeatureMembership::getOwnedMemberFeature).containsExactly(first, replacement, last);
    }

    /**
     * Configures an imported attribute beneath a part that imports the same source as its type. Both the local
     * parent and attribute replacements retain their positions before the unchanged inherited sibling.
     */
    @Test
    @DisplayName("GIVEN a nested attribute imported through two paths, WHEN redefining its parent and itself, THEN its row keeps its position")
    public void keepsImportedAttributePositionAfterParentRedefinition() {
        // GIVEN a child whose direct import duplicates the import inherited through Left
        // part def Shared { attribute x; }
        // part def Left { public import Shared::*; }
        // part def Right { attribute y; }
        // part def Nested :> Left, Right;
        // part def Root { part child : Nested { public import Shared::*; } }
        // part occurrence : Root;
        // Definition names identify the otherwise anonymous Java fixture types.
        PartDefinition shared = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage x = this.addAttribute(shared, "x");
        PartDefinition left = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addImport(left, shared, false);
        PartDefinition right = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(right, "y");
        PartDefinition nested = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(nested, left);
        this.addSuperclass(nested, right);
        PartDefinition root = SysmlFactory.eINSTANCE.createPartDefinition();
        PartUsage child = SysmlFactory.eINSTANCE.createPartUsage();
        child.setDeclaredName("child");
        this.addFeature(root, child);
        this.addTyping(child, nested);
        this.addImport(child, shared, false);
        PartUsage occurrence = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(occurrence, root);

        // WHEN collecting the initial configuration rows
        List<ContextualFeatureChain> initialRows = this.service.getConfigurableFeatureChains(occurrence);

        // THEN the imported attribute precedes its inherited sibling
        assertThat(initialRows).extracting(this.service::getFeatureChainLabel).containsExactly("^child.^x", "^child.^y");

        // WHEN materializing local redefinitions of the child and its imported attribute
        FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(occurrence, List.of(child, x));
        assertThat(result.isSuccess()).isTrue();

        // THEN the replacement row stays before the unchanged sibling
        assertThat(this.service.getConfigurableFeatureChains(occurrence)).extracting(this.service::getFeatureChainLabel)
                .containsExactly("child.x", "child.^y");
    }

    /**
     * Imports a type recursively after a private replacement hides an inherited branch. An attribute reached only
     * through another superclass keeps its position after that superclass's own attribute.
     */
    @Test
    @DisplayName("GIVEN a recursive import with a hidden branch, WHEN collecting rows, THEN the hidden branch cannot reorder visible attributes")
    public void ignoresHiddenBranchesInRecursiveImportOrder() {
        // GIVEN a private replacement hiding the only branch that imports Shared through B
        // part def Shared { attribute x; }
        // part def A { part branch { public import Shared::*; } }
        // part def B :> A { private part replacement :>> A::branch; }
        // part def Importer { attribute marker; public import B::*::**; }
        // part def Later { attribute y; public import Shared::*; }
        // part def Derived :> Importer, Later;
        // Definition names identify the otherwise anonymous Java fixture types.
        PartDefinition shared = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(shared, "x");
        PartDefinition a = SysmlFactory.eINSTANCE.createPartDefinition();
        PartUsage branch = SysmlFactory.eINSTANCE.createPartUsage();
        branch.setDeclaredName("branch");
        this.addFeature(a, branch);
        this.addImport(branch, shared, false);
        PartDefinition b = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(b, a);
        PartUsage replacement = SysmlFactory.eINSTANCE.createPartUsage();
        replacement.setDeclaredName("replacement");
        this.addFeature(b, replacement);
        replacement.getOwningMembership().setVisibility(VisibilityKind.PRIVATE);
        this.addRedefinition(replacement, branch);
        PartDefinition importer = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(importer, "marker");
        this.addImport(importer, b, true);
        PartDefinition later = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addAttribute(later, "y");
        this.addImport(later, shared, false);
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(derived, importer);
        this.addSuperclass(derived, later);

        // WHEN collecting the configuration rows through the effective imports
        List<ContextualFeatureChain> rows = this.service.getConfigurableFeatureChains(derived);

        // THEN x receives its position through Later, after y, rather than through the hidden branch
        assertThat(derived.getFeatureMembership()).extracting(membership -> membership.getOwnedMemberFeature().getDeclaredName())
                .containsExactly("marker", "y", "x");
        assertThat(rows).extracting(this.service::getFeatureChainLabel).containsExactly("^marker", "^y", "^x");
    }

    private void addImport(Namespace owner, Namespace importedNamespace, boolean recursive) {
        NamespaceImport namespaceImport = SysmlFactory.eINSTANCE.createNamespaceImport();
        owner.getOwnedRelationship().add(namespaceImport);
        namespaceImport.setImportedNamespace(importedNamespace);
        namespaceImport.setIsRecursive(recursive);
        namespaceImport.setVisibility(VisibilityKind.PUBLIC);
    }

    /**
     * Saves a value in a branch shared by two pages. The cursor from before the save still locates the
     * second page through the local parent, unless a filter excludes the replacement.
     */
    @Test
    @DisplayName("GIVEN a second page sharing the cursor's inherited parent, WHEN configuring a row, THEN the page survives the parent redefinition")
    public void keepsPageWhenItsCursorParentIsRedefined() {
        // GIVEN an inherited parent spanning two pages, with its middle child on the second page
        // part def Base { part child { attribute a; attribute b; attribute c; attribute d; } }
        // part occurrence : Base;
        // Base and occurrence name the otherwise anonymous contexts in the snippet.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        PartUsage child = SysmlFactory.eINSTANCE.createPartUsage();
        child.setDeclaredName("child");
        this.addFeature(base, child);
        this.addAttribute(child, "a");
        this.addAttribute(child, "b");
        AttributeUsage configured = this.addAttribute(child, "c");
        this.addAttribute(child, "d");
        PartUsage occurrence = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(occurrence, base);
        PaginatedData originalPage = this.service.getPaginatedConfigurableFeatureChains(occurrence, "", null, NEXT, 2);
        ContextualFeatureChain originalCursor = (ContextualFeatureChain) originalPage.rows().getLast();
        PaginatedData secondPage = this.service.getPaginatedConfigurableFeatureChains(occurrence, "", originalCursor, NEXT, 2);
        ContextualFeatureChain originalSecondPageStart = (ContextualFeatureChain) secondPage.rows().getFirst();
        assertThat(secondPage.rows()).extracting(row -> this.service.getFeatureChainLabel((ContextualFeatureChain) row))
                .containsExactly("^child.c", "^child.d");

        // WHEN saving the value and refreshing with the original cursor
        FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(occurrence, List.of(child, configured));
        assertThat(result.isSuccess()).isTrue();
        this.addValue(result.chain().getLast(), 42, false);
        PaginatedData refreshedPage = this.service.getPaginatedConfigurableFeatureChains(occurrence, "", originalCursor, NEXT, 2);

        // THEN the same page shows the configured value through the local parent
        assertThat(refreshedPage.rows()).extracting(row -> this.service.getFeatureChainLabel((ContextualFeatureChain) row))
                .containsExactly("child.c", "child.^d");
        assertThat(this.service.getLocalFeatureChainValueLabel((ContextualFeatureChain) refreshedPage.rows().getFirst())).isEqualTo("42");
        assertThat(refreshedPage.hasPreviousPage()).isTrue();
        assertThat(refreshedPage.hasNextPage()).isFalse();

        // WHEN navigating backwards from the old identifier of the newly configured row
        PaginatedData previousPage = this.service.getPaginatedConfigurableFeatureChains(occurrence, "", originalSecondPageStart, "PREV", 1);

        // THEN the previous page is available through the same replacement branch
        assertThat(previousPage.rows()).extracting(row -> this.service.getFeatureChainLabel((ContextualFeatureChain) row))
                .containsExactly("child.^b");
        assertThat(previousPage.hasNextPage()).isTrue();
        assertThat(previousPage.hasPreviousPage()).isTrue();

        // WHEN a new filter only matches the configured row and excludes the cursor's replacement
        PaginatedData filteredPage = this.service.getPaginatedConfigurableFeatureChains(occurrence, "child.c", originalCursor, NEXT, 2);

        // THEN pagination starts from the first filtered page
        assertThat(filteredPage.rows()).containsExactly(refreshedPage.rows().getFirst());
        assertThat(filteredPage.hasPreviousPage()).isFalse();
    }

    /**
     * Selects the value cell for an ordinary attribute or its shorthand redefinition and verifies that the expression
     * editor remains available in both cases.
     *
     * @param redefined
     *            whether the row targets a shorthand redefinition of the attribute
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisplayName("GIVEN an ordinary attribute, WHEN selecting its value cell directly or after redefinition, THEN the expression cell is used")
    public void keepsOrdinaryAttributeCellsEditable(boolean redefined) {
        // GIVEN an ordinary attribute, optionally redefined in a typed occurrence
        // part def Base { attribute count; }
        // part context : Base { :>> count; } // Only in the redefined case.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage count = this.addAttribute(base, "count");
        Type context = base;
        Feature feature = count;
        if (redefined) {
            PartUsage occurrence = SysmlFactory.eINSTANCE.createPartUsage();
            this.addTyping(occurrence, base);
            ReferenceUsage localCount = SysmlFactory.eINSTANCE.createReferenceUsage();
            this.addFeature(occurrence, localCount);
            this.addRedefinition(localCount, count);
            context = occurrence;
            feature = localCount;
        }

        // WHEN evaluating the real value-cell preconditions for the attribute row
        CellDescription cell = this.getValueCell(new ContextualFeatureChain(context, List.of(feature)));

        // THEN exactly one cell matches and it is the expression editor cell
        assertThat(cell.getName()).isEqualTo(CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME);
    }

    /**
     * Selects the cell for an attribute variation declared directly or through its typing definition, optionally
     * redefined locally. The variant selector retains the selected variant.
     *
     * @param fromDefinition
     *            whether the variation marker and variants belong to the typing definition
     * @param redefined
     *            whether the row targets a shorthand redefinition of the variation
     */
    @ParameterizedTest
    @CsvSource({ "false, false", "false, true", "true, false", "true, true" })
    @DisplayName("GIVEN an attribute variation, WHEN selecting its value cell, THEN the variant selector retains the selected variant")
    public void usesVariantSelectorsForAttributeVariations(boolean fromDefinition, boolean redefined) {
        // GIVEN an attribute variation with one variant, optionally typed and locally redefined
        // part def Base { variation attribute mode { variant attribute fast; } }
        // The typing alternative is: variation attribute def Modes { variant attribute fast; }
        // part def Base { attribute mode : Modes; }
        // The redefinition alternative adds: part context : Base { :>> mode; }
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage mode = this.addAttribute(base, MODE);
        Type variantOwner = mode;
        if (fromDefinition) {
            AttributeDefinition modes = SysmlFactory.eINSTANCE.createAttributeDefinition();
            modes.setIsVariation(true);
            this.addTyping(mode, modes);
            variantOwner = modes;
        } else {
            mode.setIsVariation(true);
        }
        AttributeUsage fast = SysmlFactory.eINSTANCE.createAttributeUsage();
        fast.setDeclaredName("fast");
        VariantMembership membership = SysmlFactory.eINSTANCE.createVariantMembership();
        variantOwner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(fast);
        Type context = base;
        Feature feature = mode;
        if (redefined) {
            PartUsage occurrence = SysmlFactory.eINSTANCE.createPartUsage();
            this.addTyping(occurrence, base);
            ReferenceUsage localMode = SysmlFactory.eINSTANCE.createReferenceUsage();
            this.addFeature(occurrence, localMode);
            this.addRedefinition(localMode, mode);
            context = occurrence;
            feature = localMode;
        }
        var chain = new ContextualFeatureChain(context, List.of(feature));

        // WHEN evaluating the value-cell preconditions before selecting a variant
        CellDescription cell = this.getValueCell(chain);
        var interpreter = new AQLInterpreter(List.of(), List.of(this.service), List.of(SysmlPackage.eINSTANCE));
        Map<String, Object> variables = Map.of("self", chain, "columnTargetObject", "value");

        // THEN exactly one variant selector matches and its value is initially empty
        assertThat(cell.getName()).isEqualTo("CTV-CellDescription-VariationValue");
        assertThat(interpreter.evaluateExpression(variables, cell.getValueExpression()).asObject()).isEmpty();

        // WHEN selecting fast through subsetting on the row's local feature
        Subsetting selection = SysmlFactory.eINSTANCE.createSubsetting();
        feature.getOwnedRelationship().add(selection);
        selection.setSubsettingFeature(feature);
        selection.setSubsettedFeature(fast);

        // THEN the same selector retains the selected variant
        assertThat(this.getValueCell(chain)).extracting(CellDescription::getName).isEqualTo(cell.getName());
        assertThat(interpreter.evaluateExpression(variables, cell.getValueExpression()).asObject()).contains(fast);
    }

    /**
     * Selects the value cell for an enumeration-typed attribute and verifies that an enumeration's variation marker
     * uses the enumeration selector.
     */
    @Test
    @DisplayName("GIVEN an enumeration-typed attribute, WHEN selecting its value cell, THEN the enumeration selector is used")
    public void usesEnumerationSelectorForEnumerationAttributes() {
        // GIVEN an attribute typed by an enumeration marked as a variation
        // enum def Modes; part def Base { attribute mode : Modes; }
        EnumerationDefinition modes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        modes.setIsVariation(true);
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage mode = this.addAttribute(base, MODE);
        this.addTyping(mode, modes);

        // WHEN evaluating the real value-cell preconditions for the enumeration attribute
        CellDescription cell = this.getValueCell(new ContextualFeatureChain(base, List.of(mode)));

        // THEN the enumeration attribute uses its dedicated selector
        assertThat(cell.getName()).isEqualTo("CTV-CellDescription-EnumerationValue");
    }

    /**
     * Reads a local enumeration default referencing an ordinary attribute and selects the expression cell.
     * The existing expression remains visible instead of appearing as an empty enumeration selector.
     */
    @Test
    @DisplayName("GIVEN an enumeration default referencing an attribute, WHEN selecting its value cell, THEN the expression editor preserves the reference")
    public void usesExpressionEditorForEnumerationAttributeReferences() {
        // GIVEN enum def Modes; part def Base { attribute other : Modes; attribute mode : Modes default = other; }
        EnumerationDefinition modes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage other = this.addAttribute(base, "other");
        this.addTyping(other, modes);
        AttributeUsage mode = this.addAttribute(base, MODE);
        this.addTyping(mode, modes);
        FeatureReferenceExpression expression = this.referenceTo(other);
        this.addValue(mode, expression, true);
        ContextualFeatureChain chain = new ContextualFeatureChain(base, List.of(mode));

        // WHEN evaluating the real value-cell preconditions
        CellDescription cell = this.getValueCell(chain);

        // THEN the expression editor retains the existing reference and its displayed value
        assertThat(cell.getName()).isEqualTo(CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME);
        assertThat(this.service.getLocalFeatureChainValueLabel(chain)).isEqualTo("other (default)");
        assertThat(new MetamodelQueryElementService().getValueExpression(mode)).contains(expression);
    }

    /**
     * Reads an enumeration attribute with a non-reference expression and selects the expression editor.
     * Replacing that expression with a selectable literal switches the cell back to the enumeration selector.
     */
    @Test
    @DisplayName("GIVEN an enumeration attribute with a non-reference expression, WHEN replacing it with a literal reference, THEN the expression editor switches to the selector")
    public void switchesEnumerationExpressionEditorToSelectorForLiteralReferences() {
        // GIVEN enum def Modes { enum manual; } part def Base { attribute mode : Modes = 1; }
        // The integer deliberately represents an invalid intermediate expression that must remain editable.
        EnumerationDefinition modes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        EnumerationUsage manual = this.addEnumerationValue(modes, MANUAL);
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage mode = this.addAttribute(base, MODE);
        this.addTyping(mode, modes);
        FeatureValue value = this.addValue(mode, 1, false);
        ContextualFeatureChain chain = new ContextualFeatureChain(base, List.of(mode));

        // WHEN evaluating the real value-cell preconditions for the non-reference expression
        CellDescription expressionCell = this.getValueCell(chain);

        // THEN the expression remains visible and editable
        assertThat(expressionCell.getName()).isEqualTo(CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME);
        assertThat(this.service.getLocalFeatureChainValueLabel(chain)).isEqualTo("1");

        // WHEN replacing the expression with a reference to a selectable enumeration literal
        value.getOwnedRelatedElement().clear();
        value.getOwnedRelatedElement().add(this.referenceTo(manual));
        CellDescription selector = this.getValueCell(chain);

        // THEN the enumeration selector displays the selected literal
        assertThat(selector.getName()).isEqualTo("CTV-CellDescription-EnumerationValue");
        assertThat(this.service.getLocalEnumerationValue(chain)).isSameAs(manual);
    }

    /**
     * Reads an enumeration attribute referencing a literal from another enumeration.
     * The foreign literal cannot be selected, so its expression remains editable.
     */
    @Test
    @DisplayName("GIVEN an enumeration attribute referencing a foreign literal, WHEN selecting its value cell, THEN the expression editor is used")
    public void usesExpressionEditorForForeignEnumerationLiterals() {
        // GIVEN enum def Modes; enum def OtherModes { enum manual; }
        // part def Base { attribute mode : Modes = OtherModes::manual; }
        EnumerationDefinition modes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        EnumerationDefinition otherModes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        otherModes.setDeclaredName("OtherModes");
        EnumerationUsage manual = this.addEnumerationValue(otherModes, MANUAL);
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage mode = this.addAttribute(base, MODE);
        this.addTyping(mode, modes);
        this.addValue(mode, this.referenceTo(manual), false);
        ContextualFeatureChain chain = new ContextualFeatureChain(base, List.of(mode));

        // WHEN evaluating the real value-cell preconditions for the foreign literal
        CellDescription cell = this.getValueCell(chain);

        // THEN the unselectable reference is available in the expression editor
        assertThat(cell.getName()).isEqualTo(CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME);
        assertThat(this.service.isEnumerationFeatureChain(chain)).isTrue();
    }

    /**
     * Reads an inherited enumeration default referencing an ordinary attribute from an unconfigured occurrence.
     * The value cell uses the expression editor to display the inherited reference.
     */
    @Test
    @DisplayName("GIVEN an inherited enumeration expression, WHEN selecting an unconfigured occurrence's value cell, THEN the expression editor displays the inherited value")
    public void usesExpressionEditorForInheritedExpressions() {
        // GIVEN this SysML model:
        // enum def Modes;
        // part def Base {
        //     attribute other : Modes;
        //     attribute mode : Modes default = other;
        // }
        // part context : Base;
        EnumerationDefinition modes = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        modes.setDeclaredName("Modes");
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        base.setDeclaredName("Base");
        AttributeUsage other = this.addAttribute(base, "other");
        this.addTyping(other, modes);
        AttributeUsage mode = this.addAttribute(base, MODE);
        this.addTyping(mode, modes);
        this.addValue(mode, this.referenceTo(other), true);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        context.setDeclaredName("context");
        this.addTyping(context, base);
        ContextualFeatureChain chain = new ContextualFeatureChain(context, List.of(mode));

        // WHEN evaluating the real value-cell preconditions for the unconfigured occurrence
        CellDescription cell = this.getValueCell(chain);

        // THEN the expression cell displays the inherited reference without creating a local value
        assertThat(cell.getName()).isEqualTo(CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME);
        assertThat(this.service.getLocalEnumerationValue(chain)).isNull();
        assertThat(this.service.getInheritedFeatureChainValue(chain)).isEqualTo("other");
        assertThat(this.service.getFeatureChainValueLabel(chain)).isEqualTo("other");
        assertThat(this.service.hasLocalExpression(chain)).isFalse();
        assertThat(context.getOwnedFeature()).isEmpty();
    }

    private CellDescription getValueCell(ContextualFeatureChain chain) {
        TableDescription table = (TableDescription) new CTVTableDescriptionProvider().create(colorName -> null);
        var interpreter = new AQLInterpreter(List.of(), List.of(this.service), List.of(SysmlPackage.eINSTANCE));
        Map<String, Object> variables = Map.of("self", chain, "columnTargetObject", "value");
        List<CellDescription> cells = table.getCellDescriptions().stream()
                .filter(cell -> Boolean.TRUE.equals(interpreter.evaluateExpression(variables, cell.getPreconditionExpression()).asObject().orElseThrow()))
                .toList();
        assertThat(cells).hasSize(1);
        return cells.getFirst();
    }

    /**
     * Collects default-valued inputs alongside direct and nested area formulas on a usage or definition.
     * Both the inputs and the fixed formulas remain configurable, and both multiplication expressions remain intact.
     *
     * @param context
     *            the usage or definition owning the formula and inputs
     */
    @ParameterizedTest
    @MethodSource("directAttributeContexts")
    @DisplayName("GIVEN direct and nested fixed area formulas, WHEN collecting rows, THEN inputs and formulas remain configurable without changing expressions")
    public void includesFixedFormulasWithoutChangingTheirExpressions(Type context) {
        // GIVEN part def Context {
        //     attribute width default = 2; attribute height default = 3;
        //     attribute area = width * height;
        //     part nested { attribute area = width * height; }
        // }
        // The usage case owns the same declarations in part context; names identify the Java fixture elements.
        AttributeUsage width = this.addAttribute(context, "width");
        this.addValue(width, 2, true);
        AttributeUsage height = this.addAttribute(context, "height");
        this.addValue(height, 3, true);
        AttributeUsage area = this.addAttribute(context, "area");
        OperatorExpression directProduct = this.createProduct(width, height);
        FeatureValue directValue = this.addValue(area, directProduct, false);
        PartUsage nested = SysmlFactory.eINSTANCE.createPartUsage();
        this.addFeature(context, nested);
        AttributeUsage nestedArea = this.addAttribute(nested, "area");
        OperatorExpression nestedProduct = this.createProduct(width, height);
        FeatureValue nestedValue = this.addValue(nestedArea, nestedProduct, false);

        // WHEN collecting configurable rows from the declaring context
        List<ContextualFeatureChain> rows = this.service.getConfigurableFeatureChains(context);

        // THEN the inputs and formulas keep their declaration order and their existing expressions remain unchanged
        assertThat(rows).containsExactly(new ContextualFeatureChain(context, List.of(width)), new ContextualFeatureChain(context, List.of(height)),
                new ContextualFeatureChain(context, List.of(area)), new ContextualFeatureChain(context, List.of(nested, nestedArea)));
        assertThat(directValue.getValue()).isSameAs(directProduct);
        assertThat(nestedValue.getValue()).isSameAs(nestedProduct);
        assertThat(directProduct.getArgument()).hasSize(2);
        assertThat(nestedProduct.getArgument()).hasSize(2);
        assertThat(directValue.isIsDefault()).isFalse();
        assertThat(nestedValue.isIsDefault()).isFalse();
    }

    private OperatorExpression createProduct(Feature first, Feature second) {
        OperatorExpression product = SysmlFactory.eINSTANCE.createOperatorExpression();
        product.setOperator("*");
        for (Feature operand : List.of(first, second)) {
            ParameterMembership membership = SysmlFactory.eINSTANCE.createParameterMembership();
            product.getOwnedRelationship().add(membership);
            Feature parameter = SysmlFactory.eINSTANCE.createFeature();
            parameter.setDirection(FeatureDirectionKind.IN);
            membership.getOwnedRelatedElement().add(parameter);
            this.addValue(parameter, this.referenceTo(operand), false);
        }
        return product;
    }

    private AttributeUsage addAttribute(Type owner, String name) {
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        attribute.setDeclaredName(name);
        this.addFeature(owner, attribute);
        return attribute;
    }

    private void addSuperclass(PartDefinition specific, PartDefinition general) {
        Subclassification inheritance = SysmlFactory.eINSTANCE.createSubclassification();
        specific.getOwnedRelationship().add(inheritance);
        inheritance.setSubclassifier(specific);
        inheritance.setSuperclassifier(general);
    }

    private void addFeature(Type owner, Feature feature) {
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(feature);
    }

    private void addRedefinition(Feature feature, Feature redefinedFeature) {
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        feature.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(feature);
        redefinition.setRedefinedFeature(redefinedFeature);
    }

    /**
     * Switches a directly owned usage between variants whose types specialize its declared variation definition.
     * The effective type changes, but the row, selector and complete candidate list remain available on every switch.
     */
    @Test
    @DisplayName("GIVEN a direct usage typed by a variation definition, WHEN switching more specific variants, THEN its selector and candidates remain available")
    public void keepsDeclaredVariationWhenSwitchingMoreSpecificVariants() {
        // GIVEN a direct drive usage with two variants typed by specializations of its declared variation
        // variation part def Choices {
        //     variant part electric : Electric;
        //     variant part combustion : Combustion;
        // }
        // part def Electric :> Choices;
        // part def Combustion :> Choices;
        // part def Machine { part drive : Choices; }
        // Names identify the otherwise unnamed Java fixture elements.
        PartDefinition choices = SysmlFactory.eINSTANCE.createPartDefinition();
        choices.setIsVariation(true);
        PartDefinition electricType = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(electricType, choices);
        PartDefinition combustionType = SysmlFactory.eINSTANCE.createPartDefinition();
        this.addSuperclass(combustionType, choices);
        PartUsage electric = this.addVariant(choices);
        this.addTyping(electric, electricType);
        PartUsage combustion = this.addVariant(choices);
        this.addTyping(combustion, combustionType);
        PartDefinition machine = SysmlFactory.eINSTANCE.createPartDefinition();
        PartUsage drive = SysmlFactory.eINSTANCE.createPartUsage();
        this.addFeature(machine, drive);
        this.addTyping(drive, choices);
        var chain = new ContextualFeatureChain(machine, List.of(drive));
        var mutationServices = new CTVMutationServices();

        // WHEN reading the unconfigured drive
        List<Usage> candidates = this.service.getVariationCandidates(chain);

        // THEN the declared variation supplies the selector and both candidates
        assertThat(candidates).containsExactly(electric, combustion);
        assertThat(this.service.getLocalVariationValue(chain)).isNull();
        assertThat(this.getValueCell(chain).getName()).isEqualTo("CTV-CellDescription-VariationValue");

        for (PartUsage variant : List.of(electric, combustion, electric)) {
            // WHEN selecting a variant, including switching back to the first one
            Feature configuredDrive = mutationServices.setVariationValue(chain, variant);

            // THEN its effective type is more specific, while the same row, selector and candidates remain available
            assertThat(configuredDrive).isSameAs(drive);
            assertThat(drive.getType()).containsExactlyElementsOf(variant.getType());
            assertThat(drive.getType()).doesNotContain(choices);
            assertThat(this.service.getConfigurableFeatureChains(machine)).contains(chain);
            assertThat(this.service.getVariationCandidates(chain)).containsExactly(electric, combustion);
            assertThat(this.service.getLocalVariationValue(chain)).isSameAs(variant);
            assertThat(this.getValueCell(chain).getName()).isEqualTo("CTV-CellDescription-VariationValue");
            assertThat(drive.getOwnedSubsetting()).hasSize(1);
        }
    }

    private void addTyping(Feature feature, Type type) {
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        feature.getOwnedRelationship().add(typing);
        typing.setType(type);
        typing.setTypedFeature(feature);
    }

    private FeatureValue addValue(Feature feature, int value, boolean isDefault) {
        LiteralInteger expression = SysmlFactory.eINSTANCE.createLiteralInteger();
        expression.setValue(value);
        return this.addValue(feature, expression, isDefault);
    }

    private FeatureValue addValue(Feature feature, Expression expression, boolean isDefault) {
        FeatureValue featureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        feature.getOwnedRelationship().add(featureValue);
        featureValue.setIsDefault(isDefault);
        featureValue.getOwnedRelatedElement().add(expression);
        return featureValue;
    }

    private EnumerationUsage addEnumerationValue(EnumerationDefinition enumeration, String name) {
        EnumerationUsage value = SysmlFactory.eINSTANCE.createEnumerationUsage();
        value.setDeclaredName(name);
        VariantMembership membership = SysmlFactory.eINSTANCE.createVariantMembership();
        enumeration.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(value);
        return value;
    }

    private FeatureReferenceExpression referenceTo(Feature feature) {
        FeatureReferenceExpression expression = SysmlFactory.eINSTANCE.createFeatureReferenceExpression();
        Membership membership = SysmlFactory.eINSTANCE.createMembership();
        membership.setMemberElement(feature);
        expression.getOwnedRelationship().add(membership);
        return expression;
    }

    private PartUsage addVariant(Type variation) {
        PartUsage variant = SysmlFactory.eINSTANCE.createPartUsage();
        VariantMembership membership = SysmlFactory.eINSTANCE.createVariantMembership();
        variation.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(variant);
        return variant;
    }

    private List<ContextualFeatureChain> getAllRows(Type type) {
        PaginatedData page = this.service.getPaginatedConfigurableFeatureChains(type, "", null, NEXT, 100);
        assertThat(page.hasNextPage()).as("All fixture rows fit on the first page").isFalse();
        return page.rows().stream().map(ContextualFeatureChain.class::cast).toList();
    }

    /**
     * Reads a default binding and a default initializer from their owning definition and a typed occurrence.
     * Only the initializer displays the initial-value annotation in both local and inherited cells.
     */
    @Test
    @DisplayName("GIVEN a default binding and initializer, WHEN reading local and inherited values, THEN only the initializer is marked as initial")
    public void distinguishesInheritedBindingsFromInitialValues() {
        // GIVEN a definition with a default binding and initializer, both with the same expression
        // part def Base { attribute limit default = 1; attribute count default := 1; }
        // part context : Base;
        // Base and context identify the otherwise unnamed Java fixture elements.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage limit = SysmlFactory.eINSTANCE.createAttributeUsage();
        limit.setDeclaredName("limit");
        this.addFeature(base, limit);
        this.addValue(limit, 1, true);
        AttributeUsage count = SysmlFactory.eINSTANCE.createAttributeUsage();
        count.setDeclaredName("count");
        this.addFeature(base, count);
        this.addValue(count, 1, true).setIsInitial(true);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, base);

        // WHEN collecting inherited rows and formatting each value from both contexts
        List<ContextualFeatureChain> rows = this.getAllRows(context);
        String inheritedBinding = this.service.getInheritedFeatureChainValue(new ContextualFeatureChain(context, List.of(limit)));
        String inheritedInitializer = this.service.getInheritedFeatureChainValue(new ContextualFeatureChain(context, List.of(count)));
        String localBinding = this.service.getLocalFeatureChainValueLabel(new ContextualFeatureChain(base, List.of(limit)));
        String localInitializer = this.service.getLocalFeatureChainValueLabel(new ContextualFeatureChain(base, List.of(count)));

        // THEN both attributes are visible and initialization is distinguished without repeating default in inherited cells
        assertThat(rows).containsExactly(new ContextualFeatureChain(context, List.of(limit)), new ContextualFeatureChain(context, List.of(count)));
        assertThat(inheritedBinding).isEqualTo("1");
        assertThat(inheritedInitializer).isEqualTo("1 (initial)");
        assertThat(localBinding).isEqualTo("1 (default)");
        assertThat(localInitializer).isEqualTo("1 (default) (initial)");
    }

    /**
     * Reads a local enumeration override and its inherited default. Both cells display the unqualified literal name.
     */
    @Test
    @DisplayName("GIVEN an enumeration override and default, WHEN formatting table cells, THEN both values use the unqualified literal names")
    public void displaysUnqualifiedEnumerationValues() {
        // GIVEN a pump occurrence with a local enumeration value and an inherited default
        // enum def ControlMode { enum manual; enum automatic; }
        // part def Pump { attribute controlMode : ControlMode default = ControlMode::manual; }
        // part pump : Pump { :>> controlMode = ControlMode::automatic; }
        EnumerationDefinition controlMode = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        controlMode.setDeclaredName("ControlMode");
        EnumerationUsage manual = this.addEnumerationValue(controlMode, MANUAL);
        EnumerationUsage automatic = this.addEnumerationValue(controlMode, "automatic");
        PartDefinition pumpDefinition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage mode = SysmlFactory.eINSTANCE.createAttributeUsage();
        mode.setDeclaredName("controlMode");
        this.addFeature(pumpDefinition, mode);
        this.addTyping(mode, controlMode);
        this.addValue(mode, this.referenceTo(manual), true);
        PartUsage pump = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(pump, pumpDefinition);
        ReferenceUsage localMode = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(pump, localMode);
        this.addRedefinition(localMode, mode);
        this.addValue(localMode, this.referenceTo(automatic), false);
        ContextualFeatureChain row = new ContextualFeatureChain(pump, List.of(localMode));

        // WHEN formatting the local and inherited cell labels
        String localLabel = this.service.getLocalFeatureChainValueLabel(row);
        String inheritedLabel = this.service.getInheritedFeatureChainValue(row);

        // THEN both cells display the unqualified enumeration literal names
        assertThat(localLabel).isEqualTo("automatic");
        assertThat(inheritedLabel).isEqualTo(MANUAL);
    }

    /**
     * Reads a variant selected through a shorthand redefinition from the selecting occurrence and from an
     * inheriting occurrence. The selection appears in the column corresponding to each context.
     */
    @Test
    @DisplayName("GIVEN a selected variant, WHEN reading its local and inherited rows, THEN the selection appears in the corresponding column")
    public void displaysVariantSelectionInItsContext() {
        // GIVEN a shorthand variant selection inherited by another occurrence
        // part def Base { variation part drive { variant part electric; } }
        // part selected : Base { :>> drive :> Base::drive::electric; }
        // part inherited :> selected;
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        PartUsage drive = SysmlFactory.eINSTANCE.createPartUsage();
        drive.setDeclaredName("drive");
        drive.setIsVariation(true);
        this.addFeature(base, drive);
        PartUsage electric = this.addVariant(drive);
        electric.setDeclaredName(ELECTRIC);
        PartUsage selected = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(selected, base);
        ReferenceUsage localDrive = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(selected, localDrive);
        this.addRedefinition(localDrive, drive);
        Subsetting selection = SysmlFactory.eINSTANCE.createSubsetting();
        localDrive.getOwnedRelationship().add(selection);
        selection.setSubsettingFeature(localDrive);
        selection.setSubsettedFeature(electric);
        PartUsage inherited = SysmlFactory.eINSTANCE.createPartUsage();
        Subsetting inheritance = SysmlFactory.eINSTANCE.createSubsetting();
        inherited.getOwnedRelationship().add(inheritance);
        inheritance.setSubsettingFeature(inherited);
        inheritance.setSubsettedFeature(selected);

        // WHEN collecting the configuration rows for both occurrences
        List<ContextualFeatureChain> localRows = this.getAllRows(selected);
        List<ContextualFeatureChain> inheritedRows = this.getAllRows(inherited);

        // THEN the same selection appears as local for one occurrence and inherited for the other
        assertThat(localRows).singleElement().satisfies(row -> {
            assertThat(this.service.getLocalFeatureChainValueLabel(row)).isEqualTo(ELECTRIC);
            assertThat(this.service.getInheritedFeatureChainValue(row)).isEmpty();
        });
        assertThat(inheritedRows).singleElement().satisfies(row -> {
            assertThat(this.service.getLocalFeatureChainValueLabel(row)).isEmpty();
            assertThat(this.service.getInheritedFeatureChainValue(row)).isEqualTo(ELECTRIC);
        });
    }

    /**
     * Selects a variant declared in a variation definition typing an unmarked usage. The selecting occurrence displays
     * the variant as a local value, and an inheriting occurrence displays the same variant as an inherited value.
     */
    @Test
    @DisplayName("GIVEN a variant declared in a typing definition, WHEN reading a selection locally and through inheritance, THEN both columns display the variant")
    public void displaysVariantFromTypingDefinition() {
        // GIVEN an unmarked usage typed by a variation definition owning the selected variant
        // variation part def DriveChoices { variant part electric; }
        // part def Base { part drive : DriveChoices; }
        // part selected : Base { :>> drive :> DriveChoices::electric; }
        // part inherited :> selected;
        // Base, selected and inherited identify the otherwise unnamed Java fixture elements.
        PartDefinition driveChoices = SysmlFactory.eINSTANCE.createPartDefinition();
        driveChoices.setDeclaredName("DriveChoices");
        driveChoices.setIsVariation(true);
        PartUsage electric = this.addVariant(driveChoices);
        electric.setDeclaredName(ELECTRIC);
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        PartUsage drive = SysmlFactory.eINSTANCE.createPartUsage();
        drive.setDeclaredName("drive");
        this.addFeature(base, drive);
        this.addTyping(drive, driveChoices);
        PartUsage selected = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(selected, base);
        ReferenceUsage localDrive = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(selected, localDrive);
        this.addRedefinition(localDrive, drive);
        Subsetting selection = SysmlFactory.eINSTANCE.createSubsetting();
        localDrive.getOwnedRelationship().add(selection);
        selection.setSubsettingFeature(localDrive);
        selection.setSubsettedFeature(electric);
        PartUsage inherited = SysmlFactory.eINSTANCE.createPartUsage();
        Subsetting inheritance = SysmlFactory.eINSTANCE.createSubsetting();
        inherited.getOwnedRelationship().add(inheritance);
        inheritance.setSubsettingFeature(inherited);
        inheritance.setSubsettedFeature(selected);

        // WHEN collecting rows for the selecting occurrence and the inheriting occurrence
        List<ContextualFeatureChain> localRows = this.getAllRows(selected);
        List<ContextualFeatureChain> inheritedRows = this.getAllRows(inherited);

        // THEN the variant from the typing definition appears only in the column corresponding to each context
        assertThat(localRows).singleElement().satisfies(row -> {
            assertThat(this.service.getLocalFeatureChainValueLabel(row)).isEqualTo(ELECTRIC);
            assertThat(this.service.getInheritedFeatureChainValue(row)).isEmpty();
        });
        assertThat(inheritedRows).singleElement().satisfies(row -> {
            assertThat(this.service.getLocalFeatureChainValueLabel(row)).isEmpty();
            assertThat(this.service.getInheritedFeatureChainValue(row)).isEqualTo(ELECTRIC);
        });
    }

    /**
     * Reads a locally redefined attribute and its inherited defaults with and without the variation flag. Expressions
     * are displayed for an ordinary attribute, but never replace a missing variant selection for a variation.
     *
     * @param variation
     *            whether the original attribute is a variation without a selected variant
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisplayName("GIVEN expressions on an attribute or an unselected variation, WHEN formatting local and inherited values, THEN only the ordinary attribute displays expressions")
    public void separatesVariantSelectionsFromExpressions(boolean variation) {
        // GIVEN a default expression and a local default override, without any variant selection
        // part def Base { attribute choice default = 1; }
        // part context : Base { :>> choice default = 2; }
        // part inherited :> context;
        // The variation case adds 'variation' before 'attribute choice' in Base.
        // Expressions are deliberately retained to verify that they cannot replace a missing variant selection.
        // The SysML names identify the otherwise unnamed Java fixture elements.
        PartDefinition base = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage choice = SysmlFactory.eINSTANCE.createAttributeUsage();
        choice.setIsVariation(variation);
        this.addFeature(base, choice);
        this.addValue(choice, 1, true);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, base);
        ReferenceUsage localChoice = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(context, localChoice);
        this.addRedefinition(localChoice, choice);
        this.addValue(localChoice, 2, true);
        PartUsage inherited = SysmlFactory.eINSTANCE.createPartUsage();
        Subsetting inheritance = SysmlFactory.eINSTANCE.createSubsetting();
        inherited.getOwnedRelationship().add(inheritance);
        inheritance.setSubsettingFeature(inherited);
        inheritance.setSubsettedFeature(context);
        ContextualFeatureChain localRow = new ContextualFeatureChain(context, List.of(localChoice));
        ContextualFeatureChain inheritedRow = new ContextualFeatureChain(inherited, List.of(localChoice));

        // WHEN formatting both columns from the owning context and the inheriting context
        List<String> labels = List.of(this.service.getLocalFeatureChainValueLabel(localRow),
                this.service.getInheritedFeatureChainValue(localRow),
                this.service.getLocalFeatureChainValueLabel(inheritedRow),
                this.service.getInheritedFeatureChainValue(inheritedRow));

        // THEN variations display no selection while ordinary attributes retain their local and inherited expressions
        if (variation) {
            assertThat(labels).containsExactly("", "", "", "");
        } else {
            assertThat(labels).containsExactly("2 (default)", "1", "", "2");
        }
    }

    /**
     * Reads the default for a diamond-shaped redefinition in both relationship orders and then adds a competing
     * default. The inherited column reports the most specific defaults in a stable order.
     */
    @Test
    @DisplayName("GIVEN a diamond of redefinitions, WHEN reading inherited defaults, THEN the most specific default wins regardless of relationship order")
    public void resolvesMostSpecificInheritedDefault() {
        // GIVEN a shared default and a more specific default on only one branch
        // part def Base { attribute speed default = 1; }
        // part def Left :> Base { attribute left :>> speed; }
        // part def Right :> Base { attribute right :>> speed default = 2; }
        // part def Derived :> Left, Right { attribute speed :>> Left::left, Right::right; }
        AttributeUsage baseSpeed = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addValue(baseSpeed, 1, true);
        AttributeUsage left = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addRedefinition(left, baseSpeed);
        AttributeUsage right = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addRedefinition(right, baseSpeed);
        this.addValue(right, 2, true);
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage speed = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(derived, speed);
        this.addRedefinition(speed, left);
        this.addRedefinition(speed, right);
        ContextualFeatureChain row = new ContextualFeatureChain(derived, List.of(speed));

        // WHEN reading the inherited value with the left redefinition first
        String leftFirst = this.service.getInheritedFeatureChainValue(row);
        // THEN the default on the right branch takes precedence over the shared one
        assertThat(leftFirst).isEqualTo("2");

        // WHEN reversing the order of the redefinitions
        speed.getOwnedRelationship().move(0, speed.getOwnedRelationship().getLast());
        // THEN the same default is displayed
        assertThat(this.service.getInheritedFeatureChainValue(row)).isEqualTo("2");

        // WHEN the left branch also defines its own default
        this.addValue(left, 3, true);
        // THEN both equally specific defaults are displayed
        assertThat(this.service.getInheritedFeatureChainValue(row)).isEqualTo("2, 3");

        // WHEN restoring the original redefinition order
        speed.getOwnedRelationship().move(0, speed.getOwnedRelationship().getLast());
        // THEN the displayed defaults keep their order and exclude the shared default
        assertThat(this.service.getInheritedFeatureChainValue(row)).isEqualTo("2, 3");
    }

    /**
     * Builds a redefinition diamond with an inherited fixed value and optionally an independent default. Evaluating
     * configurability and collecting inherited rows in both relationship orders must exclude the fixed attribute.
     *
     * @param competingDefault
     *            whether the left branch also provides its own default
     */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisplayName("GIVEN a redefinition diamond with a fixed value, WHEN reversing its relationships, THEN the inherited attribute remains excluded")
    public void excludesInheritedFixedValueInRedefinitionDiamond(boolean competingDefault) {
        // GIVEN a fixed value on the right branch and optionally a competing default on the left branch
        // part def Base { attribute speed default = 1; }
        // part def Left :> Base { attribute left :>> speed; } // With default = 3 when competingDefault is true.
        // part def Right :> Base { attribute right :>> speed = 2; }
        // part def Derived :> Left, Right { attribute speed :>> Left::left, Right::right; }
        // part context : Derived;
        // Definition and usage names describe the roles of the unnamed Java fixture elements.
        AttributeUsage baseSpeed = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addValue(baseSpeed, 1, true);
        AttributeUsage left = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addRedefinition(left, baseSpeed);
        if (competingDefault) {
            this.addValue(left, 3, true);
        }
        AttributeUsage right = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addRedefinition(right, baseSpeed);
        this.addValue(right, 2, false);
        PartDefinition derived = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage speed = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(derived, speed);
        this.addRedefinition(speed, left);
        this.addRedefinition(speed, right);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(context, derived);

        // WHEN evaluating configurability and collecting rows with the left branch first
        boolean leftFirstConfigurable = this.service.isConfigurableFeatureByInheritance(speed);
        List<ContextualFeatureChain> leftFirstRows = this.getAllRows(context);

        // THEN the fixed value prevents configuration even if a default is encountered first
        assertThat(leftFirstConfigurable).isFalse();
        assertThat(leftFirstRows).isEmpty();

        // WHEN reversing the relationships before evaluating configurability and collecting rows again
        speed.getOwnedRelationship().move(0, speed.getOwnedRelationship().getLast());
        boolean rightFirstConfigurable = this.service.isConfigurableFeatureByInheritance(speed);
        List<ContextualFeatureChain> rightFirstRows = this.getAllRows(context);

        // THEN the attribute remains non-configurable and absent from the inherited rows
        assertThat(rightFirstConfigurable).isFalse();
        assertThat(rightFirstRows).isEmpty();
    }

    /**
     * Verifies that an inherited default remains distinct from a local value throughout configuration. The inherited
     * value stays 100 before and after local redefinition; the local value is initially empty, then becomes 200.
     * The configured attribute must remain visible even though its local value is not a default.
     *
     * <pre>
     * part def Definition {
     *     attribute attribute default = 100;
     * }
     * part context : Definition;
     * </pre>
     *
     * The text describes the initial structure. Subsequent Java mutations redefine attribute locally in context,
     * then assign a fixed value of 200 to the local attribute.
     */
    @Test
    @DisplayName("GIVEN an inherited attribute default, WHEN setting a fixed local override, THEN both values are reported separately and the row remains visible")
    public void separatesInheritedDefaultsFromLocalOverrides() {
        // Start with an inherited default and no local configuration in context.
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(definition, attribute);
        this.addValue(attribute, 100, true);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        context.getOwnedRelationship().add(typing);
        typing.setType(definition);
        typing.setTypedFeature(context);
        var inheritedPath = new ContextualFeatureChain(context, List.of(attribute));

        // WHEN reading the inherited chain, THEN both columns display the inherited default.
        assertThat(this.service.getInheritedFeatureChainValue(inheritedPath)).isEqualTo("100");
        assertThat(this.service.getLocalFeatureChainValueLabel(inheritedPath)).isEmpty();
        assertThat(this.service.getFeatureChainValueLabel(inheritedPath)).isEqualTo("100");

        // WHEN redefining the attribute without an expression, THEN Value becomes empty.
        FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(context, List.of(attribute));
        assertThat(result.isSuccess()).isTrue();
        var localPath = new ContextualFeatureChain(context, result.chain());
        assertThat(this.service.getInheritedFeatureChainValue(localPath)).isEqualTo("100");
        assertThat(this.service.getLocalFeatureChainValueLabel(localPath)).isEmpty();
        assertThat(this.service.getFeatureChainValueLabel(localPath)).isEmpty();

        // A fixed local override changes the local value without hiding the path or replacing the inherited default.
        this.addValue(result.chain().getLast(), 200, false);
        assertThat(this.service.getInheritedFeatureChainValue(localPath)).isEqualTo("100");
        assertThat(this.service.getLocalFeatureChainValueLabel(localPath)).isEqualTo("200");
        assertThat(this.service.getFeatureChainValueLabel(localPath)).isEqualTo("200");
        assertThat(this.getAllRows(context)).contains(localPath);
    }

    /**
     * Verifies that the same default-valued feature is classified differently depending on its accessing context.
     * Accessing parent.specialized through an external context yields an inherited value of 150 and no local value.
     * Accessing specialized directly from parent yields a local value of 150 and the original inherited default of 100.
     *
     * <pre>
     * attribute original default = 100;
     * part parent {
     *     attribute specialized :>> original default = 150;
     * }
     * part context;
     * </pre>
     *
     * The Java fixture supplies the external path explicitly without connecting context to parent through typing or
     * containment. This isolates value classification from feature-chain discovery.
     */
    @Test
    @DisplayName("GIVEN a redefined attribute with its own default, WHEN reading it from two contexts, THEN the owning context sees that default as local and the external context sees it as inherited")
    public void distinguishesADefaultRedefinedElsewhereFromALocalExpression() {
        // Give the redefining feature its own default (150), distinct from the original default (100).
        AttributeUsage original = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addValue(original, 100, true);
        AttributeUsage specialized = SysmlFactory.eINSTANCE.createAttributeUsage();
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        specialized.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(specialized);
        redefinition.setRedefinedFeature(original);
        this.addValue(specialized, 150, true);
        PartUsage parent = SysmlFactory.eINSTANCE.createPartUsage();
        this.addFeature(parent, specialized);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        var inheritedPath = new ContextualFeatureChain(context, List.of(parent, specialized));

        // From outside parent, specialized's expression is inherited rather than locally configured.
        assertThat(this.service.getInheritedFeatureChainValue(inheritedPath)).isEqualTo("150");
        assertThat(this.service.getLocalFeatureChainValueLabel(inheritedPath)).isEmpty();

        // From parent itself, the same expression is local and original supplies the inherited default.
        var localPath = new ContextualFeatureChain(parent, List.of(specialized));
        assertThat(this.service.getInheritedFeatureChainValue(localPath)).isEqualTo("100");
        assertThat(this.service.getLocalFeatureChainValueLabel(localPath)).isEqualTo("150 (default)");
    }

    /**
     * Reads a directly owned attribute with a fixed value and no inherited default and checks that its row remains visible.
     *
     * <pre>
     * part context {
     *     attribute attribute = 200;
     * }
     * </pre>
     */
    @Test
    @DisplayName("GIVEN a direct attribute with a fixed value, WHEN reading its values and collecting rows, THEN its value and row remain available")
    public void includesLocallyAssignedAttributesWithoutARedefinition() {
        // GIVEN a fixed-valued direct attribute without typing or redefinition
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(context, attribute);
        this.addValue(attribute, 200, false);
        var path = new ContextualFeatureChain(context, List.of(attribute));

        // WHEN reading the local value and collecting the table rows
        List<ContextualFeatureChain> rows = this.getAllRows(context);

        // THEN the fixed value remains readable and the declaration stays configurable
        assertThat(this.service.getInheritedFeatureChainValue(path)).isEmpty();
        assertThat(this.service.getLocalFeatureChainValueLabel(path)).isEqualTo("200");
        assertThat(rows).containsExactly(path);
    }

}
