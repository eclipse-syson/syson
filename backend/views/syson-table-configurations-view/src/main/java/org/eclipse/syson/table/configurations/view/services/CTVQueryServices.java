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
     * redefinitions that assign their own fixed value remain visible even when {@link #isConfigurableFeature(Feature)}
     * returns {@code false}. Attributes with inherited fixed values and ordinary parts are excluded without pruning
     * their descendants.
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
                    return this.isAttribute(feature) && !feature.getOwnedRedefinition().isEmpty()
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
                .distinct()
                .toList();
    }

    /**
     * Computes the enumeration label shared by Select options and inherited values.
     */
    public String getEnumerationValueLabel(EnumerationUsage value) {
        return this.getFeatureName(value);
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

    public String getFeatureValue(Feature feature) {
        return this.metamodelQueryElementService.getValueExpression(feature)
                .map(this.metamodelQueryElementService::getExpressionTextualRepresentation)
                .orElse("");
    }

    /**
     * Formats inherited defaults and variant selections for display, using simple names for enumeration values and variants.
     */
    public String getInheritedFeatureChainValue(ContextualFeatureChain chain) {
        Feature feature = chain.features().getLast();
        if (this.isVariation(feature)) {
            return this.getInheritedVariantLabel(feature, this.isInherited(chain));
        }

        return this.metamodelQueryElementService.getMostSpecificInheritedDefaultExpressions(chain.context(), chain.features()).stream()
                .map(this::getExpressionLabel)
                .sorted()
                .collect(Collectors.joining(", "));
    }

    public EnumerationUsage getLocalEnumerationValue(ContextualFeatureChain chain) {
        if (this.isInherited(chain)) {
            return null;
        }
        return this.metamodelQueryElementService.getValueExpression(chain.features().getLast())
                .filter(FeatureReferenceExpression.class::isInstance)
                .map(FeatureReferenceExpression.class::cast)
                .map(FeatureReferenceExpression::getReferent)
                .filter(EnumerationUsage.class::isInstance)
                .map(EnumerationUsage.class::cast)
                .orElse(null);
    }

    public String getLocalFeatureChainValue(ContextualFeatureChain chain) {
        String value = "";
        if (!this.isInherited(chain)) {
            value = this.getFeatureValue(chain.features().getLast());
        }
        return value;
    }

    /**
     * Formats the local variant selection for variations, or the local expression for other features.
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
     * Local attribute redefinitions that assign their own fixed value remain visible. Excluding a row does not prune
     * its descendants.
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
            currentCursor = chain.resolveEffectiveChain().orElse(null);
        }
        if (currentCursor != null && !rows.contains(currentCursor)) {
            currentCursor = null;
        }
        return this.cursorBasedNavigationServices.toPaginatedData(rows, currentCursor, direction, size);
    }

    public List<Usage> getVariationCandidates(ContextualFeatureChain chain) {
        return this.getVariantCandidates(chain.features().getLast());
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
        return chain.getLocalLastFeature().flatMap(this.metamodelQueryElementService::getValueExpression).isPresent();
    }

    public boolean isAttributeFeatureChain(ContextualFeatureChain chain) {
        return this.isAttribute(chain.features().getLast());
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

    public boolean isEnumerationFeatureChain(ContextualFeatureChain chain) {
        Feature feature = chain.features().getLast();
        return !this.isVariation(feature) && feature.getType().stream().anyMatch(EnumerationDefinition.class::isInstance);
    }

    public boolean isVariationFeatureChain(ContextualFeatureChain chain) {
        return this.isVariation(chain.features().getLast());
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
            return this.getEnumerationValueLabel(enumerationValue);
        }
        return this.metamodelQueryElementService.getExpressionTextualRepresentation(expression);
    }

    private String getFeatureName(Feature feature) {
        return Optional.ofNullable(feature.escapedName()).filter(name -> !name.isEmpty()).orElse("<unnamed>");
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
        FeatureValue featureValue = this.metamodelQueryElementService.getFeatureValue(feature);
        if (featureValue == null || featureValue.getValue() == null) {
            return "";
        }
        String value = this.getExpressionLabel(featureValue.getValue());
        var label = new StringBuilder(value);
        if (!value.isBlank()) {
            if (featureValue.isIsDefault()) {
                label.append(" (default)");
            }
            if (featureValue.isIsInitial()) {
                label.append(" (initial)");
            }
        }
        return label.toString();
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

    private boolean isAttribute(Feature feature) {
        return feature.allRedefinedFeatures().stream().anyMatch(AttributeUsage.class::isInstance);
    }

    private boolean isInherited(ContextualFeatureChain chain) {
        return new RequiresRedefinitionFeatureChainPredicate().test(chain.context(), chain.features());
    }

    private boolean isVariation(Feature feature) {
        return feature.allRedefinedFeatures().stream().anyMatch(candidate -> candidate instanceof Usage usage && usage.isIsVariation());
    }

}
