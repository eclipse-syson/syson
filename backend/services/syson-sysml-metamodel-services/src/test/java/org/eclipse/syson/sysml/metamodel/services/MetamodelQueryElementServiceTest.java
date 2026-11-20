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
package org.eclipse.syson.sysml.metamodel.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.common.util.EList;
import org.eclipse.syson.sysml.ConnectionUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LibraryPackage;
import org.eclipse.syson.sysml.LiteralBoolean;
import org.eclipse.syson.sysml.MetadataDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.RequirementUsage;
import org.eclipse.syson.sysml.SuccessionAsUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.impl.AttributeUsageImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link MetamodelQueryElementService}.
 *
 * @author arichard
 */
public class MetamodelQueryElementServiceTest {

    private RequirementUsage originalRequirement;

    private RequirementUsage derivedRequirement;

    /**
     * Verifies that a feature value expression is found from its owning feature.
     */
    @Test
    public void findSingleExpressionDefinitionInFeatureValueOfSuccessionAsUsage() {
        var service = new MetamodelQueryElementService();
        SuccessionAsUsage successionAsUsage = SysmlFactory.eINSTANCE.createSuccessionAsUsage();
        FeatureValue featureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        LiteralBoolean expression = SysmlFactory.eINSTANCE.createLiteralBoolean();

        successionAsUsage.getOwnedRelationship().add(featureValue);
        featureValue.getOwnedRelatedElement().add(expression);

        assertThat(service.findSingleExpressionDefinition(successionAsUsage)).containsSame(expression);
        assertThat(service.hasSingleExpressionDefinition(successionAsUsage)).isTrue();
    }

    /**
     * Verifies that an expression reached both directly and through a feature value is counted only once.
     */
    @Test
    public void findSingleExpressionDefinitionInFeatureValueOfPartUsage() {
        var service = new MetamodelQueryElementService();
        PartUsage partUsage = SysmlFactory.eINSTANCE.createPartUsage();
        FeatureValue featureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        LiteralBoolean expression = SysmlFactory.eINSTANCE.createLiteralBoolean();

        partUsage.getOwnedRelationship().add(featureValue);
        featureValue.getOwnedRelatedElement().add(expression);

        assertThat(service.findSingleExpressionDefinition(partUsage)).containsSame(expression);
        assertThat(service.hasSingleExpressionDefinition(partUsage)).isTrue();
    }

    /**
     * Verifies that a directly owned expression is found.
     */
    @Test
    public void findSingleExpressionDefinitionDirectlyOwnedByFeatureValue() {
        var service = new MetamodelQueryElementService();
        FeatureValue featureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        LiteralBoolean expression = SysmlFactory.eINSTANCE.createLiteralBoolean();

        featureValue.getOwnedRelatedElement().add(expression);

        assertThat(service.findSingleExpressionDefinition(featureValue)).containsSame(expression);
    }

    /**
     * Verifies that distinct feature value expressions remain ambiguous.
     */
    @Test
    public void findSingleExpressionDefinitionWithMultipleFeatureValueExpressions() {
        var service = new MetamodelQueryElementService();
        SuccessionAsUsage successionAsUsage = SysmlFactory.eINSTANCE.createSuccessionAsUsage();
        FeatureValue firstFeatureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        FeatureValue secondFeatureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        LiteralBoolean firstExpression = SysmlFactory.eINSTANCE.createLiteralBoolean();
        LiteralBoolean secondExpression = SysmlFactory.eINSTANCE.createLiteralBoolean();

        successionAsUsage.getOwnedRelationship().add(firstFeatureValue);
        successionAsUsage.getOwnedRelationship().add(secondFeatureValue);
        firstFeatureValue.getOwnedRelatedElement().add(firstExpression);
        secondFeatureValue.getOwnedRelatedElement().add(secondExpression);

        assertThat(service.findSingleExpressionDefinition(successionAsUsage)).isEmpty();
        assertThat(service.hasSingleExpressionDefinition(successionAsUsage)).isFalse();
    }

    /**
     * Verifies that a {@link ConnectionUsage} annotated with {@code #derivation} is detected as a requirement
     * derivation.
     */
    @Test
    public void isRequirementDerivationOnAnnotatedConnection() {
        var service = new MetamodelQueryElementService();
        var derivation = this.createDerivation(true, false);

        assertThat(service.isRequirementDerivation(derivation)).isTrue();
    }

    /**
     * Verifies that a plain {@link ConnectionUsage} is not detected as a requirement derivation.
     */
    @Test
    public void isRequirementDerivationOnPlainConnection() {
        var service = new MetamodelQueryElementService();
        var connection = SysmlFactory.eINSTANCE.createConnectionUsage();

        assertThat(service.isRequirementDerivation(connection)).isFalse();
    }

    /**
     * Verifies that the ends of a derivation are resolved from the {@code #original} and {@code #derive} metadata, and
     * not from the order in which the ends are declared.
     */
    @Test
    public void derivationEndsAreResolvedFromTheirMetadata() {
        var service = new MetamodelQueryElementService();
        var derivation = this.createDerivation(true, true);

        assertThat(service.getDerivationOriginalEnd(derivation)).isSameAs(this.originalRequirement);
        assertThat(service.getDerivationDerivedEnd(derivation)).isSameAs(this.derivedRequirement);
    }

    /**
     * Verifies that the ends of a derivation whose ends are not annotated fall back on the end order defined by the
     * {@code DerivationConnections::Derivation} connection definition.
     */
    @Test
    public void derivationEndsFallBackOnEndOrder() {
        var service = new MetamodelQueryElementService();
        var derivation = this.createDerivation(false, false);

        assertThat(service.getDerivationOriginalEnd(derivation)).isSameAs(this.originalRequirement);
        assertThat(service.getDerivationDerivedEnd(derivation)).isSameAs(this.derivedRequirement);
    }

    /**
     * Builds a chain where every attribute is a candidate. Selecting its most specific feature must retain only
     * the last attribute and read each feature's direct redefinitions once, regardless of chain length.
     *
     * @param length
     *            the number of attributes in the chain
     */
    @ParameterizedTest
    @ValueSource(ints = { 50, 100 })
    @DisplayName("GIVEN a chain of candidate attributes, WHEN selecting the most specific feature, THEN each feature is visited once")
    public void visitsEachFeatureOnceInAChain(int length) {
        // GIVEN a chain of redefinitions with candidates ordered from the oldest to the most specific
        // attribute a0; attribute a1 :>> a0; attribute a2 :>> a1; ... attribute aN :>> a(N-1);
        // Indexed names describe the otherwise unnamed Java fixture elements; N is length minus one.
        List<CountingAttributeUsage> attributes = new ArrayList<>();
        for (int index = 0; index < length; index++) {
            var attribute = new CountingAttributeUsage();
            if (!attributes.isEmpty()) {
                this.addRedefinition(attribute, attributes.getLast());
            }
            attributes.add(attribute);
        }
        Set<Feature> candidates = new LinkedHashSet<>(attributes);
        attributes.forEach(CountingAttributeUsage::resetRedefinitionReads);

        // WHEN selecting the most specific candidate across the entire chain
        List<Feature> mostSpecific = new MetamodelQueryElementService().getMostSpecificFeatures(candidates);

        // THEN only the last attribute remains and no feature's outgoing edges are read twice
        assertThat(mostSpecific).containsExactly(attributes.getLast());
        assertThat(attributes).allSatisfy(attribute -> assertThat(attribute.redefinitionReads).isEqualTo(1));
        assertThat(candidates).containsExactlyElementsOf(attributes);
    }

    /**
     * Builds two independent candidates sharing a non-candidate ancestor which redefines a third candidate.
     * Selection must retain both branches, remove the transitive ancestor and read the shared edges only once.
     */
    @Test
    @DisplayName("GIVEN a diamond with a non-candidate intermediate feature, WHEN selecting the most specific features, THEN both branches remain and shared ancestors are visited once")
    public void visitsSharedAncestorsOnceInADiamond() {
        // GIVEN two independent candidates sharing an intermediate ancestor outside the candidate set
        // attribute base; attribute intermediate :>> base;
        // attribute left :>> intermediate; attribute right :>> intermediate;
        // These names describe the otherwise unnamed Java fixture elements.
        var base = new CountingAttributeUsage();
        var intermediate = new CountingAttributeUsage();
        var left = new CountingAttributeUsage();
        var right = new CountingAttributeUsage();
        this.addRedefinition(intermediate, base);
        this.addRedefinition(left, intermediate);
        this.addRedefinition(right, intermediate);
        List<CountingAttributeUsage> attributes = List.of(base, intermediate, left, right);
        attributes.forEach(CountingAttributeUsage::resetRedefinitionReads);

        // WHEN selecting candidates without including the intermediate ancestor
        List<Feature> mostSpecific = new MetamodelQueryElementService().getMostSpecificFeatures(Set.of(base, left, right));

        // THEN both branches remain and the intermediate feature still propagates the removal of base
        assertThat(mostSpecific).containsExactlyInAnyOrder(left, right);
        assertThat(attributes).allSatisfy(attribute -> assertThat(attribute.redefinitionReads).isEqualTo(1));
    }

    private void addRedefinition(Feature feature, Feature redefinedFeature) {
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        feature.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(feature);
        redefinition.setRedefinedFeature(redefinedFeature);
    }

    /**
     * Builds the equivalent of {@code #derivation connection { end #original ::> original; end #derive ::> derived; }}.
     *
     * @param annotateEnds
     *            whether the ends are annotated with the {@code #original} and {@code #derive} metadata
     * @param derivedEndFirst
     *            whether the derived end is declared before the original one
     * @return the created derivation
     */
    private ConnectionUsage createDerivation(boolean annotateEnds, boolean derivedEndFirst) {
        var library = SysmlFactory.eINSTANCE.createLibraryPackage();
        library.setDeclaredName("RequirementDerivation");
        var derivationMetadata = this.addMetadataDefinition(library, "DerivationMetadata");
        var originalMetadata = this.addMetadataDefinition(library, "OriginalRequirementMetadata");
        var derivedMetadata = this.addMetadataDefinition(library, "DerivedRequirementMetadata");

        this.originalRequirement = SysmlFactory.eINSTANCE.createRequirementUsage();
        this.originalRequirement.setDeclaredName("article5Compliance");
        this.derivedRequirement = SysmlFactory.eINSTANCE.createRequirementUsage();
        this.derivedRequirement.setDeclaredName("paymentDelayPrevention");

        var derivation = SysmlFactory.eINSTANCE.createConnectionUsage();
        this.applyMetadata(derivation, derivationMetadata);

        MetadataDefinition originalEndMetadata = null;
        MetadataDefinition derivedEndMetadata = null;
        if (annotateEnds) {
            originalEndMetadata = originalMetadata;
            derivedEndMetadata = derivedMetadata;
        }
        var originalEnd = this.createEnd(this.originalRequirement, originalEndMetadata);
        var derivedEnd = this.createEnd(this.derivedRequirement, derivedEndMetadata);
        if (derivedEndFirst) {
            derivation.getOwnedRelationship().add(derivedEnd);
            derivation.getOwnedRelationship().add(originalEnd);
        } else {
            derivation.getOwnedRelationship().add(originalEnd);
            derivation.getOwnedRelationship().add(derivedEnd);
        }
        return derivation;
    }

    private MetadataDefinition addMetadataDefinition(LibraryPackage library, String name) {
        var metadataDefinition = SysmlFactory.eINSTANCE.createMetadataDefinition();
        metadataDefinition.setDeclaredName(name);
        var membership = SysmlFactory.eINSTANCE.createOwningMembership();
        membership.getOwnedRelatedElement().add(metadataDefinition);
        library.getOwnedRelationship().add(membership);
        return metadataDefinition;
    }

    private void applyMetadata(Element element, MetadataDefinition metadataDefinition) {
        var metadataUsage = SysmlFactory.eINSTANCE.createMetadataUsage();
        var featureTyping = SysmlFactory.eINSTANCE.createFeatureTyping();
        featureTyping.setType(metadataDefinition);
        metadataUsage.getOwnedRelationship().add(featureTyping);
        var membership = SysmlFactory.eINSTANCE.createOwningMembership();
        membership.getOwnedRelatedElement().add(metadataUsage);
        element.getOwnedRelationship().add(membership);
    }

    /**
     * Builds the equivalent of {@code end #original ::> referencedRequirement;}.
     * <p>
     * The SysML importer owns the ends of a connection body through a plain {@link FeatureMembership} and flags the end
     * feature with {@code isEnd = true}, rather than using an {@code EndFeatureMembership}, so the same shape is used
     * here.
     * </p>
     *
     * @param referencedRequirement
     *            the requirement referenced by the end
     * @param endMetadata
     *            the metadata applied on the end, or {@code null} for an end without metadata
     * @return the membership owning the created end
     */
    private FeatureMembership createEnd(RequirementUsage referencedRequirement, MetadataDefinition endMetadata) {
        var end = SysmlFactory.eINSTANCE.createReferenceUsage();
        end.setIsEnd(true);
        var referenceSubsetting = SysmlFactory.eINSTANCE.createReferenceSubsetting();
        referenceSubsetting.setReferencedFeature(referencedRequirement);
        end.getOwnedRelationship().add(referenceSubsetting);
        if (endMetadata != null) {
            this.applyMetadata(end, endMetadata);
        }
        var featureMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        featureMembership.getOwnedRelatedElement().add(end);
        return featureMembership;
    }

    /**
     * A real EMF attribute counting reads of its direct redefinitions.
     *
     * @author Jerome Gout
     */
    private static final class CountingAttributeUsage extends AttributeUsageImpl {

        private int redefinitionReads;

        @Override
        public EList<Redefinition> getOwnedRedefinition() {
            this.redefinitionReads++;
            return super.getOwnedRedefinition();
        }

        private void resetRedefinitionReads() {
            this.redefinitionReads = 0;
        }
    }
}
