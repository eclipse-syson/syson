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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.sirius.components.emf.tables.CursorBasedNavigationServices;
import org.eclipse.sirius.components.tables.descriptions.PaginatedData;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Definition;
import org.eclipse.syson.sysml.EnumerationDefinition;
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureChainExpression;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralBoolean;
import org.eclipse.syson.sysml.LiteralInfinity;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.LiteralRational;
import org.eclipse.syson.sysml.LiteralString;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.metamodel.services.AccessibleFeatureChainsComputer;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.NonStandardLibraryFeaturePredicate;
import org.eclipse.syson.sysml.metamodel.services.RequiresRedefinitionFeatureChainPredicate;

/**
 * Query services for the Configurations Table View.
 *
 * @author Jerome Gout
 */
public class CTVQueryServices {

    private final CursorBasedNavigationServices cursorBasedNavigationServices = new CursorBasedNavigationServices();

    private final MetamodelQueryElementService metamodelQueryElementService = new MetamodelQueryElementService();

    /**
     * Collects configurable attributes and variations, including their shorthand redefinitions. Local attribute
     * redefinitions that assign their own fixed value remain visible on fully local paths even when
     * {@link #isConfigurableFeature(Feature)} returns {@code false}. Ordinary fixed declarations, inherited fixed
     * values and ordinary parts are excluded without pruning their descendants.
     * Simple and enumeration-typed attributes follow the same rule: removing the default flag hides a declaration,
     * but keeps a fully local redefinition that owns its value.
     *
     * @param type
     *            the context from which feature chains are accessed
     * @return the feature chains in declaration order, keeping the positions of redefined features
     */
    public List<ContextualFeatureChain> getConfigurableFeatureChains(Type type) {
        RequiresRedefinitionFeatureChainPredicate requiresRedefinition = new RequiresRedefinitionFeatureChainPredicate();
        return new AccessibleFeatureChainsComputer(type, new NonStandardLibraryFeaturePredicate().and(this::isActiveVariantFeature),
                (context, chain) -> {
                    Feature feature = chain.getLast();
                    if (this.isConfigurableFeature(feature)) {
                        return true;
                    }
                    // Owning a declaration locally is not sufficient to retain a fixed value; a local override is required.
                    return this.isAttribute(feature)
                            && !feature.getOwnedRedefinition().isEmpty()
                            && this.metamodelQueryElementService.getValueExpression(feature).isPresent()
                            && !requiresRedefinition.test(context, chain);
                }, new CTVFeatureMembershipOrder()::order).compute()
                .map(features -> new ContextualFeatureChain(type, features))
                .toList();
    }

    public List<EnumerationUsage> getEnumerationCandidates(ContextualFeatureChain chain) {
        return chain.features().getLast().getType().stream()
                .filter(EnumerationDefinition.class::isInstance)
                .map(EnumerationDefinition.class::cast)
                .flatMap(definition -> definition.getEnumeratedValue().stream())
                .filter(candidate -> this.hasEnumerationReferenceName(candidate) || this.getCopyableEnumerationLiteral(candidate).isPresent())
                .distinct()
                .toList();
    }

    /**
     * Returns the inherited enumeration default for an inherited chain, otherwise its locally owned value.
     * An inherited selection requires every default to resolve to the same candidate, by reference or literal value.
     *
     * @param chain
     *            the contextual feature chain whose enumeration value is displayed
     * @return the selected literal, or {@code null} when no unique inherited literal or local literal is available
     */
    public EnumerationUsage getEnumerationValue(ContextualFeatureChain chain) {
        if (!this.isInherited(chain)) {
            return this.getLocalEnumerationValue(chain);
        }
        List<EnumerationUsage> candidates = this.getEnumerationCandidates(chain);
        EnumerationUsage selected = null;
        for (FeatureValue defaultValue : this.metamodelQueryElementService.getMostSpecificInheritedDefaultValues(chain.context(), chain.features())) {
            EnumerationUsage candidate = this.findEnumerationCandidate(defaultValue.getValue(), candidates);
            if (candidate == null || (selected != null && selected != candidate)) {
                selected = null;
                break;
            }
            selected = candidate;
        }
        return selected;
    }

    /**
     * Computes the enumeration label shared by Select options and inherited values.
     * Anonymous literals use their value expression, or {@code <unnamed>} when no expression is available.
     */
    public String getEnumerationValueLabel(EnumerationUsage value) {
        return Optional.ofNullable(value.escapedName()).filter(name -> !name.isEmpty())
                .orElseGet(() -> this.metamodelQueryElementService.getValueExpression(value)
                        .map(this.metamodelQueryElementService::getExpressionTextualRepresentation)
                        .filter(label -> !label.isBlank())
                        .orElse("<unnamed>"));
    }

    /**
     * Builds a dotted path using escaped names, falling back to short names or {@code <unnamed>}. Each segment requiring
     * redefinition in its accessing context is prefixed with {@code ^}; the context advances after each segment.
     *
     * @param chain
     *            the contextual feature chain to label
     * @return the path with per-segment inheritance markers
     */
    public String getFeatureChainLabel(ContextualFeatureChain chain) {
        RequiresRedefinitionFeatureChainPredicate requiresRedefinition = new RequiresRedefinitionFeatureChainPredicate();
        Type context = chain.context();
        StringJoiner name = new StringJoiner(".");
        for (Feature feature : chain.features()) {
            String segmentName = this.getFeatureName(feature);
            if (requiresRedefinition.test(context, List.of(feature))) {
                segmentName = '^' + segmentName;
            }
            name.add(segmentName);
            context = feature;
        }
        return name.toString();
    }

    /**
     * Formats the Value column using the inherited value for an inherited chain and only the owned value for a local chain.
     */
    public String getFeatureChainValueLabel(ContextualFeatureChain chain) {
        if (this.isInherited(chain)) {
            return this.getInheritedFeatureChainValue(chain);
        }
        return this.getLocalFeatureChainValueLabel(chain);
    }

    /**
     * Formats the inherited value of the last feature for the Inherited Value column. Variations display selected
     * variant names; other features display default expressions from their most specific inherited value sources.
     * The last feature's own value contributes when the chain requires a local redefinition in its accessing context.
     * Multiple inherited values are sorted and joined with commas. Enumeration literals use unqualified names.
     * Initializers are annotated with {@code (initial)}; the inherited default annotation is omitted.
     *
     * @param chain
     *            the non-null, non-empty feature chain and its accessing context
     * @return the inherited value label, or an empty string when no inherited value or variant selection is available
     */
    public String getInheritedFeatureChainValue(ContextualFeatureChain chain) {
        Feature feature = chain.features().getLast();
        if (this.isVariation(feature)) {
            return this.getInheritedVariantLabel(feature, this.isInherited(chain));
        }

        return this.metamodelQueryElementService.getMostSpecificInheritedDefaultValues(chain.context(), chain.features()).stream()
                .map(value -> this.getFeatureValueLabel(value, false))
                .sorted()
                .collect(Collectors.joining(", "));
    }

    /**
     * Resolves the locally owned value to a selectable enumeration member.
     *
     * @param chain
     *            the contextual feature chain whose local value is read
     * @return the referenced member or unique match by literal value, or {@code null} if there is no local selection
     */
    public EnumerationUsage getLocalEnumerationValue(ContextualFeatureChain chain) {
        if (this.isInherited(chain)) {
            return null;
        }
        List<EnumerationUsage> candidates = this.getEnumerationCandidates(chain);
        return this.metamodelQueryElementService.getValueExpression(chain.features().getLast())
                .map(expression -> this.findEnumerationCandidate(expression, candidates))
                .orElse(null);
    }

    /**
     * Formats only the locally owned value of the last feature. Returns an empty string when the chain
     * requires a local redefinition in its accessing context. Otherwise, variations display their locally selected
     * variant names, sorted and joined with commas; other features display their locally owned expression.
     * Enumeration literals use unqualified names. Non-blank expression labels are annotated with {@code (default)}
     * and {@code (initial)} when the corresponding feature value flags are set.
     *
     * @param chain
     *            the non-null, non-empty feature chain and its accessing context
     * @return the local value label, or an empty string for an inherited chain or a missing local value or selection
     */
    public String getLocalFeatureChainValueLabel(ContextualFeatureChain chain) {
        if (this.isInherited(chain)) {
            return "";
        }
        Feature feature = chain.features().getLast();
        String label;
        if (this.isVariation(feature)) {
            label = this.getVariantLabel(this.getSelectedVariants(feature, this.getVariantCandidates(feature)));
        } else {
            label = this.getLocalExpressionLabel(feature);
        }
        return label;
    }

    public Usage getLocalVariationValue(ContextualFeatureChain chain) {
        if (this.isInherited(chain)) {
            return null;
        }
        Feature feature = chain.features().getLast();
        return this.getSelectedVariants(feature, this.getVariantCandidates(feature)).stream()
                .findFirst()
                .orElse(null);
    }

    /**
     * Pages through the configurable feature chains in declaration order, keeping the positions of redefined
     * features, after filtering their labels. A cursor can follow a local redefinition. If the resolved cursor
     * row is absent from the filtered results, returns the first page.
     * Local attribute redefinitions with their own fixed values remain visible on fully local paths.
     * Ordinary fixed declarations are excluded. Excluding a row does not prune its descendants.
     *
     * @param type
     *            the context from which feature chains are accessed
     * @param globalFilterData
     *            the substring to match in row labels, or a blank or {@code null} value to show all rows
     * @param cursor
     *            the row from which to navigate, or {@code null} for the first page
     * @param direction
     *            the pagination direction
     * @param size
     *            the maximum number of rows on the page
     * @return the resulting page and its navigation information
     */
    public PaginatedData getPaginatedConfigurableFeatureChains(Type type, String globalFilterData, Object cursor, String direction, int size) {
        List<ContextualFeatureChain> featureChains = this.getConfigurableFeatureChains(type);
        if (globalFilterData != null && !globalFilterData.isBlank()) {
            featureChains = featureChains.stream()
                    .filter(chain -> this.getFeatureChainLabel(chain).contains(globalFilterData))
                    .toList();
        }
        List<Object> rows = new ArrayList<>(featureChains);
        Object currentCursor = null;
        if (cursor instanceof ContextualFeatureChain chain && chain.context() == type) {
            currentCursor = this.resolveEffectiveChain(chain).orElse(null);
        }
        if (currentCursor != null && !rows.contains(currentCursor)) {
            currentCursor = null;
        }
        return this.cursorBasedNavigationServices.toPaginatedData(rows, currentCursor, direction, size);
    }

    /**
     * Resolves a local binding to an offered variant, including dotted feature-chain expressions.
     * Initializers and expressions that do not reference an offered variant are not selection bindings.
     */
    public Usage getVariantBinding(FeatureValue value, List<Usage> candidates) {
        Feature target = null;
        if (!value.isIsInitial()) {
            if (value.getValue() instanceof FeatureReferenceExpression reference) {
                target = reference.getReferent();
            } else if (value.getValue() instanceof FeatureChainExpression expression && expression.getTargetFeature() != null) {
                target = expression.getTargetFeature().getFeatureTarget();
            }
        }
        if (target instanceof Usage variant && candidates.contains(variant)) {
            return variant;
        }
        return null;
    }

    public List<Usage> getVariationCandidates(ContextualFeatureChain chain) {
        return this.getVariantCandidates(chain.features().getLast());
    }

    /**
     * Returns the inherited selection for an inherited chain, otherwise only its locally owned selection.
     * Several distinct inherited variants leave the selector empty.
     *
     * @param chain
     *            the contextual feature chain whose variant selection is displayed
     * @return the selected variant, or {@code null} when no unique inherited variant or local selection is available
     */
    public Usage getVariationValue(ContextualFeatureChain chain) {
        Usage value = null;
        if (this.isInherited(chain)) {
            List<Usage> inheritedVariants = this.getEffectiveSelectedVariants(chain.features().getLast(), true);
            if (inheritedVariants.size() == 1) {
                value = inheritedVariants.getFirst();
            }
        } else {
            value = this.getLocalVariationValue(chain);
        }
        return value;
    }

    /**
     * Checks whether the last feature of a contextual chain has an expression defined locally.
     * Inherited expressions are ignored, including when a local redefinition exists without an expression of its own.
     *
     * @param chain
     *            the feature chain resolved relative to its configuration context
     * @return {@code true} if the last local feature owns a value expression
     */
    public boolean hasLocalExpression(ContextualFeatureChain chain) {
        return chain.getLastLocalFeature().flatMap(this.metamodelQueryElementService::getValueExpression).isPresent();
    }

    /**
     * Determines whether a feature is an attribute without a value or with only default values from its most specific
     * value sources, or a variation of any usage kind. Redefined features supply the effective kind and values for
     * shorthand redefinitions. Unlike row selection, this predicate excludes fixed local attribute overrides.
     *
     * @param feature
     *            the feature whose configurability is evaluated
     * @return whether the feature is configurable
     */
    public boolean isConfigurableFeature(Feature feature) {
        // A declaration such as ':>> parameter;' creates a ReferenceUsage even when parameter is an attribute or a variation.
        // Check the redefined features as well to recognize these configurable parameters.
        return this.isAttribute(feature) && this.getEffectiveFeatureValues(feature).stream()
                .allMatch(FeatureValue::isIsDefault)
                || this.isVariation(feature);
    }

    /**
     * Checks whether the last feature uses an enumeration selector rather than a variant selector.
     *
     * @param chain the contextual feature chain
     * @return whether the feature is typed by an enumeration and is not a variation
     */
    public boolean isEnumerationFeatureChain(ContextualFeatureChain chain) {
        Feature feature = chain.features().getLast();
        return !this.isVariation(feature) && feature.getType().stream().anyMatch(EnumerationDefinition.class::isInstance);
    }

    /**
     * Uses the enumeration selector for inherited attributes with candidates, even when the default cannot be matched.
     * Local references and matching scalar values also use the selector. A scalar without a match keeps the selector
     * only when an anonymous value can be selected as a replacement.
     *
     * @param chain
     *            the contextual feature chain whose displayed value determines the editor
     * @return whether the enumeration value can be displayed with the selector
     */
    public boolean isEnumerationSelectableFeatureChain(ContextualFeatureChain chain) {
        if (!this.isEnumerationFeatureChain(chain)) {
            return false;
        }
        boolean selectable;
        if (this.isInherited(chain)) {
            selectable = !this.getEnumerationCandidates(chain).isEmpty();
        } else {
            List<EnumerationUsage> candidates = this.getEnumerationCandidates(chain);
            selectable = this.metamodelQueryElementService.getValueExpression(chain.features().getLast())
                    .map(expression -> this.findEnumerationCandidate(expression, candidates) != null
                            || (this.getComparableLiteralValue(expression) != null
                                    && candidates.stream().anyMatch(candidate -> !this.hasEnumerationReferenceName(candidate))))
                    .orElse(true);
        }
        return selectable;
    }

    /**
     * Checks whether a feature chain can be edited with the expression editor.
     *
     * @param chain
     *            the non-null, non-empty feature chain to edit
     * @return whether the last feature is an attribute that uses neither a variation nor an enumeration selector
     */
    public boolean isExpressionEditableFeatureChain(ContextualFeatureChain chain) {
        Feature feature = chain.features().getLast();
        return this.isAttribute(feature) && !this.isVariation(feature) && !this.isEnumerationSelectableFeatureChain(chain);
    }

    /**
     * Checks whether the last feature represents a variation.
     *
     * @param chain the contextual feature chain
     * @return whether the feature uses a variant selector
     */
    public boolean isVariationFeatureChain(ContextualFeatureChain chain) {
        return this.isVariation(chain.features().getLast());
    }

    Optional<Expression> getCopyableEnumerationLiteral(EnumerationUsage candidate) {
        return this.metamodelQueryElementService.getValueExpression(candidate)
                .filter(expression -> this.getComparableLiteralValue(expression) != null);
    }

    boolean hasEnumerationReferenceName(EnumerationUsage candidate) {
        String name = candidate.escapedName();
        return name != null && !name.isBlank();
    }

    private List<FeatureValue> getEffectiveFeatureValues(Feature feature) {
        Map<Feature, FeatureValue> values = new HashMap<>();
        for (Feature source : feature.allRedefinedFeatures()) {
            source.getOwnedRelationship().stream()
                    .filter(FeatureValue.class::isInstance)
                    .map(FeatureValue.class::cast)
                    .findFirst()
                    .ifPresent(value -> values.put(source, value));
        }
        return this.metamodelQueryElementService.getMostSpecificFeatures(values.keySet()).stream()
                .map(values::get)
                .toList();
    }

    private List<Usage> getEffectiveSelectedVariants(Feature feature, boolean includeFeature) {
        List<Usage> candidates = this.getVariantCandidates(feature);
        Map<Feature, List<Usage>> selections = new HashMap<>();
        for (Feature source : this.getRedefinitionSources(feature, includeFeature)) {
            List<Usage> variants = this.getSelectedVariants(source, candidates);
            if (!variants.isEmpty()) {
                selections.put(source, variants);
            }
        }
        return this.metamodelQueryElementService.getMostSpecificFeatures(selections.keySet()).stream()
                .flatMap(source -> selections.get(source).stream())
                .distinct()
                .toList();
    }

    private EnumerationUsage findEnumerationCandidate(Expression expression, List<EnumerationUsage> candidates) {
        if (expression instanceof FeatureReferenceExpression reference
                && reference.getReferent() instanceof EnumerationUsage enumeration && candidates.contains(enumeration)) {
            return enumeration;
        }
        Object value = this.getComparableLiteralValue(expression);
        EnumerationUsage selected = null;
        if (value != null) {
            List<EnumerationUsage> matches = candidates.stream()
                    .filter(candidate -> this.metamodelQueryElementService.getValueExpression(candidate)
                            .map(this::getComparableLiteralValue)
                            .filter(value::equals)
                            .isPresent())
                    .limit(2)
                    .toList();
            if (matches.size() == 1) {
                selected = matches.getFirst();
            }
        }
        return selected;
    }

    private Object getComparableLiteralValue(Expression expression) {
        return switch (expression) {
            // SysML's int fits exactly in a double. Normalize signed zero so both spellings match.
            case LiteralInteger literal -> (double) literal.getValue();
            case LiteralRational literal when Double.isFinite(literal.getValue()) -> literal.getValue() + 0.0;
            case LiteralBoolean literal -> literal.isValue();
            case LiteralString literal -> literal.getValue();
            case LiteralInfinity literal -> LiteralInfinity.class;
            case null, default -> null;
        };
    }

    private String getExpressionLabel(Expression expression) {
        if (expression instanceof FeatureReferenceExpression reference
                && reference.getReferent() instanceof EnumerationUsage enumerationValue && !enumerationValue.eIsProxy()) {
            return this.getEnumerationValueLabel(enumerationValue);
        }
        return this.metamodelQueryElementService.getExpressionTextualRepresentation(expression);
    }

    private String getFeatureName(Feature feature) {
        return Optional.ofNullable(feature.escapedName()).filter(name -> !name.isEmpty()).orElse("<unnamed>");
    }

    private String getFeatureValueLabel(FeatureValue featureValue, boolean showDefault) {
        if (featureValue == null || featureValue.getValue() == null) {
            return "";
        }
        String value = this.getExpressionLabel(featureValue.getValue());
        var label = new StringBuilder(value);
        if (!value.isBlank()) {
            if (showDefault && featureValue.isIsDefault()) {
                label.append(" (default)");
            }
            if (featureValue.isIsInitial()) {
                label.append(" (initial)");
            }
        }
        return label.toString();
    }

    private String getInheritedVariantLabel(Feature feature, boolean includeFeature) {
        return this.getVariantLabel(this.getEffectiveSelectedVariants(feature, includeFeature));
    }

    private String getLocalExpressionLabel(Feature feature) {
        return this.getFeatureValueLabel(this.metamodelQueryElementService.getFeatureValue(feature), true);
    }

    private List<Feature> getRedefinitionSources(Feature feature, boolean includeFeature) {
        return feature.allRedefinedFeatures().stream()
                .filter(source -> includeFeature || source != feature)
                .toList();
    }

    private List<Usage> getSelectedVariants(Feature feature, List<Usage> candidates) {
        Stream<Usage> subsettings = feature.getOwnedSubsetting().stream()
                .map(Subsetting::getSubsettedFeature)
                .filter(Usage.class::isInstance)
                .map(Usage.class::cast)
                .filter(candidates::contains);
        Stream<Usage> bindings = feature.getOwnedRelationship().stream()
                .filter(FeatureValue.class::isInstance)
                .map(FeatureValue.class::cast)
                .map(value -> this.getVariantBinding(value, candidates))
                .filter(Objects::nonNull);
        return Stream.concat(subsettings, bindings)
                .distinct()
                .toList();
    }

    private List<Usage> getVariantCandidates(Feature feature) {
        return feature.allRedefinedFeatures().stream()
                .filter(Usage.class::isInstance)
                .map(Usage.class::cast)
                .flatMap(usage -> Stream.concat(usage.getVariant().stream(), this.getVariationDefinitions(usage)
                        .flatMap(definition -> definition.getVariant().stream())))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private String getVariantLabel(List<Usage> variants) {
        return variants.stream()
                .map(this::getFeatureName)
                .distinct()
                .sorted()
                .collect(Collectors.joining(", "));
    }

    /**
     * Keeps declared variation definitions even when a selected variant contributes a more specific effective type.
     * Effective definitions also cover usages whose typing comes from a subsetting.
     */
    private Stream<Definition> getVariationDefinitions(Usage usage) {
        return Stream.concat(usage.getOwnedTyping().stream().map(FeatureTyping::getType), usage.getDefinition().stream())
                .filter(Definition.class::isInstance)
                .map(Definition.class::cast)
                .filter(definition -> !(definition instanceof EnumerationDefinition) && definition.isIsVariation())
                .distinct();
    }

    /**
     * Hides saved overrides of inactive variants without removing them or traversing their descendants.
     * Common parameters and declarations unrelated to the offered variants remain available.
     */
    private boolean isActiveVariantFeature(Type context, Feature feature) {
        if (!(context instanceof Feature variation) || feature.getOwnedRedefinition().isEmpty() || !this.isVariation(variation)) {
            return true;
        }
        List<Feature> sources = feature.allRedefinedFeatures().stream().filter(source -> source != feature).toList();
        boolean variantParameter = this.getVariantCandidates(variation).stream()
                .flatMap(variant -> variant.getFeature().stream())
                .anyMatch(sources::contains);
        boolean active = true;
        if (variantParameter) {
            // Declared typings supply common parameters independently of the current selection's effective type.
            Stream<Feature> commonParameters = variation.allRedefinedFeatures().stream()
                    .flatMap(source -> Stream.concat(source.getOwnedTyping().stream()
                            .map(FeatureTyping::getType).filter(Objects::nonNull).flatMap(type -> type.getFeature().stream()),
                            source.getOwnedFeature().stream().filter(owned -> source != variation && owned.getOwnedRedefinition().isEmpty())));
            Stream<Feature> activeParameters = this.getEffectiveSelectedVariants(variation, true).stream()
                    .flatMap(variant -> variant.getFeature().stream());
            active = Stream.concat(commonParameters, activeParameters).anyMatch(sources::contains);
        }
        return active;
    }

    private boolean isAttribute(Feature feature) {
        return feature.allRedefinedFeatures().stream().anyMatch(AttributeUsage.class::isInstance);
    }

    private boolean isInherited(ContextualFeatureChain chain) {
        return new RequiresRedefinitionFeatureChainPredicate().test(chain.context(), chain.features());
    }

    private boolean isVariation(Feature feature) {
        // A feature is a variation if it or any feature it redefines is a usage that is explicitly marked as a variation
        // or is typed by a non-enumeration definition marked as a variation.
        return feature.allRedefinedFeatures().stream()
                .filter(Usage.class::isInstance)
                .map(Usage.class::cast)
                .anyMatch(usage -> usage.isIsVariation() || this.getVariationDefinitions(usage).findAny().isPresent());
    }

    /**
     * Resolves a pagination cursor after an edit may have replaced one or more inherited segments.
     *
     * @param chain
     *            the cursor chain to resolve against its current context
     * @return the effective chain, or an empty optional if any segment cannot be resolved uniquely
     */
    private Optional<ContextualFeatureChain> resolveEffectiveChain(ContextualFeatureChain chain) {
        List<Feature> effectiveFeatures = new ArrayList<>(chain.features().size());
        Type owner = chain.context();
        for (Feature source : chain.features()) {
            Optional<Feature> effective = this.metamodelQueryElementService.resolveEffectiveFeature(owner, source);
            if (effective.isEmpty()) {
                return Optional.empty();
            }
            Feature feature = effective.get();
            effectiveFeatures.add(feature);
            owner = feature;
        }
        return Optional.of(new ContextualFeatureChain(chain.context(), effectiveFeatures));
    }

}
