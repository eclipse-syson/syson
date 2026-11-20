/*******************************************************************************
 * Copyright (c) 2025, 2026 Obeo.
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
package org.eclipse.syson.sysml.metamodel.services.redefinition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.List;

import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionComputer;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.sysml.util.SysMLTestModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks explicit rollback and the lifecycle of a feature-chain redefinition computation.
 *
 * @author Jerome Gout
 */
public class FeatureChainRedefinitionRollbackTest {

    /**
     * Materializes child.value in contexts with no local features, a local prefix or a complete local chain.
     * Explicit rollback removes only the new memberships, preserves existing relationships and can be repeated safely.
     *
     * @param contextName
     *            the fixture occurrence defining the existing local features
     */
    @ParameterizedTest
    @ValueSource(strings = { "shared", "partial", "complete" })
    @DisplayName("GIVEN an inherited or locally configured chain, WHEN rolling back its successful redefinition, THEN only newly created memberships are removed")
    public void rollsBackOnlyCreatedMemberships(String contextName) throws IOException {
        // GIVEN the reuse fixture, whose XMI comment contains its equivalent textual SysML
        SysMLTestModel model = SysMLTestModel.load("/feature-chains/feature-chain-reuse.xmi");
        PartUsage context = model.get(PartUsage.class, "FeatureChainReuse::" + contextName);
        PartUsage child = model.get(PartUsage.class, "FeatureChainReuse::Root::child");
        AttributeUsage value = model.get(AttributeUsage.class, "FeatureChainReuse::Child::value");
        List<Relationship> originalRelationships = List.copyOf(context.getOwnedRelationship());
        List<Feature> originalLocalFeatures = List.copyOf(context.getOwnedFeature());
        List<Feature> originalNestedFeatures = originalLocalFeatures.stream().flatMap(feature -> feature.getOwnedFeature().stream()).toList();
        List<List<Relationship>> originalLocalRelationships = originalLocalFeatures.stream()
                .map(feature -> List.copyOf(feature.getOwnedRelationship())).toList();
        List<Relationship> sourceRelationships = List.copyOf(child.getOwnedRelationship());
        var computer = new FeatureChainRedefinitionComputer(new MetamodelMutationElementService());

        // WHEN materializing the selected chain successfully
        FeatureChainRedefinitionResult result = computer.compute(context, List.of(child, value));

        // THEN the complete local chain is available before rollback
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.chain()).hasSize(2);
        assertThat(result.chain().getLast().getOwningMembership().eContainer()).isSameAs(result.chain().getFirst());

        // WHEN a subsequent operation fails and the caller rolls back the redefinitions
        computer.rollback();

        // THEN newly created memberships are detached while original features and relationships are preserved
        assertThat(context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
        assertThat(context.getOwnedFeature()).containsExactlyElementsOf(originalLocalFeatures);
        for (int index = 0; index < originalLocalFeatures.size(); index++) {
            assertThat(originalLocalFeatures.get(index).getOwnedRelationship()).containsExactlyElementsOf(originalLocalRelationships.get(index));
        }
        for (Feature feature : result.chain()) {
            if (!originalLocalFeatures.contains(feature) && !originalNestedFeatures.contains(feature)) {
                assertThat(feature.getOwningMembership().eContainer()).isNull();
            }
        }
        assertThat(child.getOwnedRelationship()).containsExactlyElementsOf(sourceRelationships);

        // WHEN the caller rolls back the same operation again
        computer.rollback();

        // THEN the restored model remains unchanged
        assertThat(context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
    }

    /**
     * Extends an existing local parameter prefix through the third inherited parameter, then rolls back the operation.
     * Both newly required parameters are removed even though only the selected third parameter appears in the result.
     */
    @Test
    @DisplayName("GIVEN a local first parameter, WHEN rolling back the selection of a later parameter, THEN all new prefix parameters are removed and the first is preserved")
    public void rollsBackAdditionalRequiredParameters() throws IOException {
        // GIVEN the parameter fixture, whose XMI comment contains its equivalent textual SysML
        SysMLTestModel model = SysMLTestModel.load("/feature-chains/simple-parameter-redefinitions.xmi");
        Type context = model.get(Type.class, "SimpleParameterRedefinitions::processUse");
        Feature first = model.get(Feature.class, "SimpleParameterRedefinitions::Process::input");
        Feature selected = model.get(Feature.class, "SimpleParameterRedefinitions::Process::currentState");
        var service = new MetamodelMutationElementService();
        FeatureChainRedefinitionResult initial = service.redefineFeatureChain(context, List.of(first));
        assertThat(initial.isSuccess()).isTrue();
        List<Feature> originalFeatures = List.copyOf(context.getOwnedFeature());
        List<Relationship> originalRelationships = List.copyOf(context.getOwnedRelationship());
        List<Relationship> originalFirstRelationships = List.copyOf(originalFeatures.getFirst().getOwnedRelationship());
        var computer = new FeatureChainRedefinitionComputer(service);

        // WHEN materializing the third parameter and its required prefix
        FeatureChainRedefinitionResult result = computer.compute(context, List.of(selected));

        // THEN the second and third parameters are created, while only the selected third is returned
        assertThat(result.isSuccess()).isTrue();
        assertThat(context.getOwnedFeature()).hasSize(3);
        assertThat(result.chain()).containsExactly(context.getOwnedFeature().getLast());
        List<Feature> addedParameters = List.copyOf(context.getOwnedFeature().subList(1, 3));

        // WHEN rolling back after a subsequent operation fails
        computer.rollback();

        // THEN both new parameters disappear and the original local parameter is unchanged
        assertThat(context.getOwnedFeature()).containsExactlyElementsOf(originalFeatures);
        assertThat(context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
        assertThat(originalFeatures.getFirst().getOwnedRelationship()).containsExactlyElementsOf(originalFirstRelationships);
        for (Feature parameter : addedParameters) {
            assertThat(parameter.getOwningMembership().eContainer()).isNull();
        }
    }

    /**
     * Attempts to use one computer twice after a successful operation. The second computation is rejected and
     * the first operation remains available for explicit rollback.
     */
    @Test
    @DisplayName("GIVEN a computer already used successfully, WHEN computing another chain, THEN reuse is rejected and the first computation can still be rolled back")
    public void rejectsAnotherComputationOnTheSameInstance() throws IOException {
        // GIVEN a successful redefinition in the shared occurrence from the textual reuse fixture
        SysMLTestModel model = SysMLTestModel.load("/feature-chains/feature-chain-reuse.xmi");
        PartUsage context = model.get(PartUsage.class, "FeatureChainReuse::shared");
        PartUsage child = model.get(PartUsage.class, "FeatureChainReuse::Root::child");
        List<Relationship> originalRelationships = List.copyOf(context.getOwnedRelationship());
        var computer = new FeatureChainRedefinitionComputer(new MetamodelMutationElementService());
        FeatureChainRedefinitionResult result = computer.compute(context, List.of(child));
        assertThat(result.isSuccess()).isTrue();
        List<Relationship> computedRelationships = List.copyOf(context.getOwnedRelationship());

        // WHEN trying to start another computation with the same tracker
        // THEN reuse fails without changing the model or the first computation's rollback information
        assertThatThrownBy(() -> computer.compute(context, List.of(child))).isInstanceOf(IllegalStateException.class);
        assertThat(context.getOwnedRelationship()).containsExactlyElementsOf(computedRelationships);

        // WHEN rolling back the original computation
        computer.rollback();

        // THEN the context returns to its original relationships
        assertThat(context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
    }
}
