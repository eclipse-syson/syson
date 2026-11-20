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
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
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
     * declarations and redefinitions that assign their own fixed value remain visible on fully local paths even when
     * {@link #isConfigurableFeature(Feature)} returns {@code false}, including enumeration values.
     * Inherited fixed values and ordinary parts are excluded
     * without pruning their descendants.
     *
     * @param type
     *            the context from which feature chains are accessed
     * @return the feature chains in declaration order, keeping the positions of redefined features
     */
    public List<ContextualFeatureChain> getConfigurableFeatureChains(Type type) {
        RequiresRedefinitionFeatureChainPredicate requiresRedefinition = new RequiresRedefinitionFeatureChainPredicate();
        return new AccessibleFeatureChainsComputer(type, new NonStandardLibraryFeaturePredicate(),
                (context, chain) -> {
                    Feature feature = chain.getLast();
                    if (this.isConfigurableFeature(feature)) {
                        return true;
                    }
                    return this.isAttribute(feature)
                            && this.metamodelQueryElementService.getValueExpression(feature).isPresent()
                            && !requiresRedefinition.test(context, chain);
                }, new CTVFeatureMembershipOrder()::order).compute()
                .map(features -> new ContextualFeatureChain(type, features))
                .toList();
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
     * Formats the local value of the last feature for the Value column. Returns an empty string when the chain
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

    /**
     * Pages through the configurable feature chains in declaration order, keeping the positions of redefined
     * features, after filtering their labels. A cursor can follow a local redefinition. If the resolved cursor
     * row is absent from the filtered results, returns the first page.
     * Attributes with their own fixed values remain visible on fully local paths. Excluding a row does not prune its descendants.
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
     * Checks whether a feature chain can be edited with the expression editor.
     *
     * @param chain
     *            the non-null, non-empty feature chain to edit
     * @return whether the last feature is an attribute that is not a variation
     */
    public boolean isExpressionEditableFeatureChain(ContextualFeatureChain chain) {
        Feature feature = chain.features().getLast();
        return this.isAttribute(feature) && !this.isVariation(feature);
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

    private String getExpressionLabel(Expression expression) {
        if (expression instanceof FeatureReferenceExpression reference
                && reference.getReferent() instanceof EnumerationUsage enumerationValue && !enumerationValue.eIsProxy()) {
            return this.getFeatureName(enumerationValue);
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
        List<Usage> candidates = this.getVariantCandidates(feature);
        Map<Feature, List<Usage>> selections = new HashMap<>();
        for (Feature source : this.getRedefinitionSources(feature, includeFeature)) {
            List<Usage> variants = this.getSelectedVariants(source, candidates);
            if (!variants.isEmpty()) {
                selections.put(source, variants);
            }
        }
        List<Usage> variants = this.metamodelQueryElementService.getMostSpecificFeatures(selections.keySet()).stream()
                .flatMap(source -> selections.get(source).stream())
                .toList();
        return this.getVariantLabel(variants);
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
        return feature.getOwnedSubsetting().stream()
                .map(Subsetting::getSubsettedFeature)
                .filter(Usage.class::isInstance)
                .map(Usage.class::cast)
                .filter(candidates::contains)
                .toList();
    }

    private List<Usage> getVariantCandidates(Feature feature) {
        return feature.allRedefinedFeatures().stream()
                .filter(Usage.class::isInstance)
                .map(Usage.class::cast)
                .flatMap(usage -> Stream.concat(usage.getVariant().stream(), usage.getDefinition().stream()
                        .filter(Definition.class::isInstance)
                        .map(Definition.class::cast)
                        .flatMap(definition -> definition.getVariant().stream())))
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
                .anyMatch(usage -> usage.isIsVariation() || usage.getDefinition().stream()
                        .anyMatch(type -> type instanceof Definition definition && !(definition instanceof EnumerationDefinition) && definition.isIsVariation()));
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
