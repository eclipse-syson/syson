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
package org.eclipse.syson.services.helpers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.sirius.emfjson.resource.JsonResourceFactoryImpl;
import org.eclipse.syson.sysml.ActionDefinition;
import org.eclipse.syson.sysml.ActionUsage;
import org.eclipse.syson.sysml.Behavior;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.Subclassification;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.impl.BehaviorImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests feature dependency analysis used by semantic deletion.
 *
 * @author Arthur Daussy
 */
class FeatureDependencyAnalysisTest {

    private static final String CHILD = "child";

    private static final String LOCAL = "local";

    private static final String SOURCE = "source";

    private static final String PARENT = "parent";

    private Resource resource;

    @BeforeEach
    void beforeEach() {
        ResourceSet resourceSet = new ResourceSetImpl();
        EPackageRegistryImpl registry = new EPackageRegistryImpl();
        registry.put(SysmlPackage.eNS_URI, SysmlPackage.eINSTANCE);
        resourceSet.setPackageRegistry(registry);
        this.resource = new JsonResourceFactoryImpl().createResource(URI.createURI("model.sysml"));
        resourceSet.getResources().add(this.resource);
        resourceSet.eAdapters().add(new ECrossReferenceAdapter());
    }

    @Test
    @DisplayName("GIVEN a cycle reached through an acyclic prefix, WHEN finding a redefinition cycle, THEN the closed path follows actual redefinition targets and excludes the prefix")
    void findCycleInRedefinitionOrder() {
        // GIVEN this intentionally cyclic SysML model:
        // part root;
        // part a redefines root, c;
        // part b redefines a;
        // part c redefines b;
        Feature root = this.addRootFeature("root");
        Feature a = this.addRootFeature("a");
        Feature b = this.addRootFeature("b");
        Feature c = this.addRootFeature("c");
        this.redefine(a, root);
        this.redefine(a, c);
        this.redefine(b, a);
        this.redefine(c, b);

        // WHEN checking the dependencies affected by deleting root, while a, b and c survive.
        List<Feature> cycle = new FeatureDependencyAnalysis().findSurvivingRedefinitionCycle(Set.of(root));

        // THEN the path closes a -> c -> b -> a in redefining-to-redefined order, without the unrelated root.
        assertThat(cycle).containsExactly(a, c, b, a);
    }

    @Test
    @DisplayName("GIVEN a surviving self redefinition, WHEN deleting its other target, THEN the reported path repeats the surviving feature")
    void findSelfRedefinitionCycle() {
        // GIVEN this intentionally cyclic SysML model:
        // part root;
        // part self redefines root, self;
        Feature root = this.addRootFeature("root");
        Feature self = this.addRootFeature("self");
        this.redefine(self, root);
        this.redefine(self, self);

        // WHEN checking root's deletion scope, self remains outside it.
        List<Feature> cycle = new FeatureDependencyAnalysis().findSurvivingRedefinitionCycle(Set.of(root));

        // THEN the same feature appears at both ends of the reported cycle.
        assertThat(cycle).containsExactly(self, self);
    }

    @Test
    @DisplayName("GIVEN a cycle wholly inside the deletion scope, WHEN checking its surviving dependents, THEN the internal cycle does not block deletion")
    void allowWhollyDeletedCycleWithSurvivingDependent() {
        // GIVEN this intentionally cyclic SysML model:
        // part a redefines b;
        // part b redefines a;
        // part kept redefines a;
        Feature a = this.addRootFeature("a");
        Feature b = this.addRootFeature("b");
        Feature kept = this.addRootFeature("kept");
        this.redefine(a, b);
        this.redefine(b, a);
        this.redefine(kept, a);

        // WHEN a and b are both scheduled for deletion, kept is the only surviving dependent.
        List<Feature> cycle = new FeatureDependencyAnalysis().findSurvivingRedefinitionCycle(Set.of(a, b));

        // THEN the only cycle disappears entirely, so no surviving cycle is reported.
        assertThat(cycle).isEmpty();
    }

    @Test
    @DisplayName("GIVEN overlapping internal and mixed cycles, WHEN deleting the internal pair, THEN the reported cycle includes the surviving participant")
    void findSurvivorInOverlappingCycles() {
        // GIVEN this intentionally cyclic SysML model:
        // part a redefines b;
        // part b redefines a, kept;
        // part kept redefines a;
        Feature a = this.addRootFeature("a");
        Feature b = this.addRootFeature("b");
        Feature kept = this.addRootFeature("kept");
        this.redefine(a, b);
        this.redefine(b, a);
        this.redefine(b, kept);
        this.redefine(kept, a);

        // WHEN the a -> b -> a cycle is fully deleted, it must not hide kept -> a -> b -> kept.
        List<Feature> cycle = new FeatureDependencyAnalysis().findSurvivingRedefinitionCycle(Set.of(a, b));

        // THEN report the actual cycle through kept, rather than the harmless fully deleted pair.
        assertThat(cycle).containsExactly(kept, a, b, kept);
    }

    @Test
    @DisplayName("GIVEN shared redefinition paths, WHEN checking both deleted roots together, THEN converging branches are not mistaken for cycles")
    void checkSharedAcyclicDependencies() {
        // GIVEN this SysML model:
        // part first;
        // part second;
        // part left redefines first;
        // part right redefines first, second;
        // part leaf redefines left, right;
        Feature first = this.addRootFeature("first");
        Feature second = this.addRootFeature("second");
        Feature left = this.addRootFeature("left");
        Feature right = this.addRootFeature("right");
        Feature leaf = this.addRootFeature("leaf");
        this.redefine(left, first);
        this.redefine(right, first);
        this.redefine(right, second);
        this.redefine(leaf, left);
        this.redefine(leaf, right);
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();

        // WHEN checking the union of both roots' dependencies, including the shared diamond.
        List<Feature> cycle = analysis.findSurvivingRedefinitionCycle(Set.of(first, second));

        // THEN sharing a dependency does not constitute a cycle.
        assertThat(cycle).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a deep redefinition chain, WHEN checking for cycles, THEN traversal completes without recursive stack growth")
    void checkDeepRedefinitionChainWithoutRecursion() {
        // GIVEN this SysML model family with 1024 declarations:
        // part p0;
        // part p$i redefines p$previous;
        // Instantiate the second declaration for i = 1..1023, with previous = i - 1, in increasing order.
        List<Feature> chain = new ArrayList<>();
        for (int index = 0; index < 1024; index++) {
            Feature current = this.addRootFeature("p" + index);
            if (!chain.isEmpty()) {
                this.redefine(current, chain.getLast());
            }
            chain.add(current);
        }
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();

        // WHEN checking the complete dependency chain reachable from its first feature.
        List<Feature> cycle = analysis.findSurvivingRedefinitionCycle(Set.of(chain.getFirst()));

        // THEN no cycle is reported; depth alone does not exhaust the Java call stack.
        assertThat(cycle).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a completed analysis, WHEN a new instance analyzes the model after adding a subtype, THEN the new result reflects the change and the previous result is preserved")
    void analyzeWithNewInstanceAfterModelChanges() {
        // GIVEN this initial KerML model, with the inverse-reference adapter installed:
        // behavior Parent {
        //     in feature p;
        // }
        Behavior parent = SysmlFactory.eINSTANCE.createBehavior();
        parent.setDeclaredName("Parent");
        this.resource.getContents().add(parent);
        Feature source = SysmlFactory.eINSTANCE.createFeature();
        source.setDeclaredName("p");
        source.setDirection(FeatureDirectionKind.IN);
        FeatureMembership sourceMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        sourceMembership.getOwnedRelatedElement().add(source);
        parent.getOwnedRelationship().add(sourceMembership);
        Set<Feature> before = new FeatureDependencyAnalysis().findDirectDependents(source);

        // WHEN this subtype is added and a new API instance analyzes p:
        // behavior Child :> Parent {
        //     in feature q;
        // }
        Behavior child = SysmlFactory.eINSTANCE.createBehavior();
        child.setDeclaredName("Child");
        this.resource.getContents().add(child);
        Subclassification specialization = SysmlFactory.eINSTANCE.createSubclassification();
        specialization.setSubclassifier(child);
        specialization.setSuperclassifier(parent);
        child.getOwnedRelationship().add(specialization);
        Feature local = SysmlFactory.eINSTANCE.createFeature();
        local.setDeclaredName("q");
        local.setDirection(FeatureDirectionKind.IN);
        FeatureMembership localMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        localMembership.getOwnedRelatedElement().add(local);
        child.getOwnedRelationship().add(localMembership);
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> after = analysis.findDirectDependents(source);
        Set<Feature> localDependents = analysis.findDirectDependents(local);

        // THEN q implicitly redefines p; the first result remains an independent snapshot without that edge.
        assertThat(before).isEmpty();
        assertThat(after).containsExactly(local);
        assertThat(localDependents).isEmpty();
        assertThat(local.getOwnedRelationship()).isEmpty();
        assertThat(source.eContainer()).isSameAs(sourceMembership);
        assertThat(local.eContainer()).isSameAs(localMembership);
    }

    @Test
    @DisplayName("GIVEN a cached dependency query, WHEN attempting to clear its result, THEN the mutation is rejected and later queries preserve the dependent")
    void preserveCachedDependentsAgainstCallerMutation() {
        // GIVEN this SysML model, with the inverse-reference adapter installed:
        // part source;
        // part local redefines source;
        Feature source = this.addRootFeature(SOURCE);
        Feature local = this.addRootFeature(LOCAL);
        this.redefine(local, source);
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);
        assertThat(dependents).containsExactly(local);

        // WHEN a caller tries to clear the cached query result.
        assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(dependents::clear);

        // THEN the same analysis still finds the original dependent without any model changes.
        assertThat(analysis.findDirectDependents(source)).containsExactly(local);
    }

    @Test
    @DisplayName("GIVEN a dependency analysis, WHEN querying a null feature, THEN the query rejects the invalid argument")
    void rejectNullFeature() {
        // GIVEN an analysis ready to query the model.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();

        // WHEN querying without a feature, THEN reject the argument before inspecting the model.
        assertThatNullPointerException().isThrownBy(() -> analysis.findDirectDependents(null));
    }

    @Test
    @DisplayName("GIVEN a nested feature and cross-document redefinitions, WHEN querying direct dependents, THEN the relationships are found without mutation")
    void findDirectDependentsAcrossDocuments() {
        // GIVEN this SysML equivalent of the model, split across two documents:
        // model.sysml:
        // package root {
        //     package nested {
        //         part source;
        //     }
        // }
        //
        // other.sysml:
        // part dependent redefines root::nested::source {
        //     in ref contained;
        // }
        // part terminal redefines dependent::contained;
        // The fixture uses a plain KerML Feature for contained instead of a SysML ReferenceUsage.
        // Both have the same containment, direction and incoming redefinition for this analysis.
        Package root = SysmlFactory.eINSTANCE.createPackage();
        root.setDeclaredName("root");
        this.resource.getContents().add(root);
        Package nested = SysmlFactory.eINSTANCE.createPackage();
        nested.setDeclaredName("nested");
        this.addMember(root, nested);
        Feature source = SysmlFactory.eINSTANCE.createPartUsage();
        source.setDeclaredName(SOURCE);
        this.addMember(nested, source);
        Feature dependent = SysmlFactory.eINSTANCE.createPartUsage();
        dependent.setDeclaredName("dependent");
        Resource other = new JsonResourceFactoryImpl().createResource(URI.createURI("other.sysml"));
        this.resource.getResourceSet().getResources().add(other);
        other.getContents().add(dependent);
        this.redefine(dependent, source);
        Feature contained = this.addParameter(dependent, "contained", FeatureDirectionKind.IN);
        Feature terminal = SysmlFactory.eINSTANCE.createPartUsage();
        terminal.setDeclaredName("terminal");
        other.getContents().add(terminal);
        this.redefine(terminal, contained);

        // WHEN querying the nested source and the parameter contained by its dependent.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> sourceDependents = analysis.findDirectDependents(source);
        Set<Feature> containedDependents = analysis.findDirectDependents(contained);

        // THEN the queries find both incoming redefinitions and preserve the original model.
        assertThat(sourceDependents).containsExactly(dependent);
        assertThat(containedDependents).containsExactly(terminal);
        assertThat(source.eContainer()).isNotNull();
        assertThat(dependent.eResource()).isSameAs(other);
        assertThat(terminal.getOwnedRedefinition()).extracting(redefinition -> redefinition.getRedefinedFeature()).containsExactly(contained);
    }

    @Test
    @DisplayName("GIVEN a diamond with cyclic and self redefinitions, WHEN querying direct dependents, THEN each query returns only its incoming neighbors")
    void analyzeExplicitDiamondAndCycles() {
        // GIVEN this intentionally cyclic SysML model; semantic validation is not exercised:
        // part root redefines leaf, root;
        // part left redefines root;
        // part right redefines root;
        // part leaf redefines left, right;
        Feature root = this.addRootFeature("root");
        Feature left = this.addRootFeature("left");
        Feature right = this.addRootFeature("right");
        Feature leaf = this.addRootFeature("leaf");
        this.redefine(left, root);
        this.redefine(right, root);
        this.redefine(leaf, left);
        this.redefine(leaf, right);
        this.redefine(root, leaf);
        this.redefine(root, root);

        // WHEN querying each feature of the diamond with the same analysis.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> rootDependents = analysis.findDirectDependents(root);
        Set<Feature> leftDependents = analysis.findDirectDependents(left);
        Set<Feature> rightDependents = analysis.findDirectDependents(right);
        Set<Feature> leafDependents = analysis.findDirectDependents(leaf);

        // THEN each feature has its own direct dependents, including the explicit self dependency.
        assertThat(rootDependents).containsExactlyInAnyOrder(root, left, right);
        assertThat(leftDependents).containsExactly(leaf);
        assertThat(rightDependents).containsExactly(leaf);
        assertThat(leafDependents).containsExactly(root);
    }

    @Test
    @DisplayName("GIVEN a subclassifying action definition, WHEN analyzing its inherited input, THEN its local input is an implicit dependent")
    void analyzeImplicitDependentsThroughSubclassification() {
        // GIVEN this SysML equivalent (parameters are constructed as plain KerML Features):
        // action def parent {
        //     in ref source;
        // }
        // action def child :> parent {
        //     in ref local;
        // }
        ActionDefinition parent = this.addRootActionDefinition(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        ActionDefinition child = this.addRootActionDefinition(CHILD);
        Subclassification specialization = SysmlFactory.eINSTANCE.createSubclassification();
        specialization.setSpecific(child);
        specialization.setGeneral(parent);
        child.getOwnedRelationship().add(specialization);
        Feature local = this.addParameter(child, LOCAL, FeatureDirectionKind.IN);

        // WHEN analyzing the inherited parameter without changing the model.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN the local parameter is an implicit dependent and no explicit redefinition is materialized.
        assertThat(dependents).containsExactly(local);
        assertThat(analysis.findDirectDependents(local)).isEmpty();
        assertThat(local.getOwnedRelationship()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a typed action usage, WHEN analyzing its definition's input, THEN its local input is an implicit dependent")
    void analyzeImplicitDependentsThroughFeatureTyping() {
        // GIVEN this SysML equivalent (parameters are constructed as plain KerML Features):
        // action def parent {
        //     in ref source;
        // }
        // action child : parent {
        //     in ref local;
        // }
        ActionDefinition parent = this.addRootActionDefinition(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        ActionUsage child = this.addRootActionUsage(CHILD);
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        typing.setTypedFeature(child);
        typing.setType(parent);
        child.getOwnedRelationship().add(typing);
        Feature local = this.addParameter(child, LOCAL, FeatureDirectionKind.IN);

        // WHEN analyzing the inherited parameter without changing the model.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN the local parameter is an implicit dependent and no explicit redefinition is materialized.
        assertThat(dependents).containsExactly(local);
        assertThat(analysis.findDirectDependents(local)).isEmpty();
        assertThat(local.getOwnedRelationship()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an action usage redefining a specialized usage, WHEN analyzing the inherited input, THEN the redefining usage's local input is an implicit dependent")
    void analyzeImplicitDependentsThroughRedefinition() {
        // GIVEN this SysML view of the inherited parameter signature:
        // action def parent {
        //     in ref source;
        // }
        // action featureParent : parent;
        // action child redefines featureParent {
        //     in ref local;
        // }
        // The EMF fixture uses a generic Specialization from featureParent to parent, rather than FeatureTyping.
        // Parameters are plain KerML Features rather than ReferenceUsages; both details preserve this synthetic fixture.
        ActionDefinition parent = this.addRootActionDefinition(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        ActionUsage featureParent = this.addRootActionUsage("featureParent");
        this.specialize(featureParent, parent);
        ActionUsage child = this.addRootActionUsage(CHILD);
        this.redefine(child, featureParent);
        Feature local = this.addParameter(child, LOCAL, FeatureDirectionKind.IN);

        // WHEN analyzing the inherited parameter without changing the model.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN the local parameter is an implicit dependent and no explicit redefinition is materialized.
        assertThat(dependents).containsExactly(local);
        assertThat(analysis.findDirectDependents(local)).isEmpty();
        assertThat(local.getOwnedRelationship()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an action usage subsetting a specialized usage, WHEN analyzing the inherited input, THEN the subsetting usage's local input is an implicit dependent")
    void analyzeImplicitDependentsThroughSubsetting() {
        // GIVEN this SysML view of the inherited parameter signature:
        // action def parent {
        //     in ref source;
        // }
        // action featureParent : parent;
        // action child :> featureParent {
        //     in ref local;
        // }
        // The EMF fixture uses a generic Specialization from featureParent to parent, rather than FeatureTyping.
        // Parameters are plain KerML Features rather than ReferenceUsages; both details preserve this synthetic fixture.
        ActionDefinition parent = this.addRootActionDefinition(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        ActionUsage featureParent = this.addRootActionUsage("featureParent");
        this.specialize(featureParent, parent);
        ActionUsage child = this.addRootActionUsage(CHILD);
        Subsetting subsetting = SysmlFactory.eINSTANCE.createSubsetting();
        subsetting.setSubsettingFeature(child);
        subsetting.setSubsettedFeature(featureParent);
        child.getOwnedRelationship().add(subsetting);
        Feature local = this.addParameter(child, LOCAL, FeatureDirectionKind.IN);

        // WHEN analyzing the inherited parameter without changing the model.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN the local parameter is an implicit dependent and no explicit redefinition is materialized.
        assertThat(dependents).containsExactly(local);
        assertThat(analysis.findDirectDependents(local)).isEmpty();
        assertThat(local.getOwnedRelationship()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a conjugated action definition, WHEN analyzing the original input, THEN the conjugated local output is an implicit dependent")
    void analyzeImplicitDependentsThroughConjugation() {
        // GIVEN these SysML declarations (parameters are constructed as plain KerML Features):
        // action def parent {
        //     in ref source;
        // }
        // action def child {
        //     out ref local;
        // }
        // EMF additionally attaches a Conjugation to child, with conjugatedType = child and originalType = parent.
        // This action conjugation is synthetic: SysML conjugated definitions are port definitions.
        ActionDefinition parent = this.addRootActionDefinition(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        ActionDefinition child = this.addRootActionDefinition(CHILD);
        Conjugation conjugation = SysmlFactory.eINSTANCE.createConjugation();
        conjugation.setConjugatedType(child);
        conjugation.setOriginalType(parent);
        child.getOwnedRelationship().add(conjugation);
        Feature local = this.addParameter(child, LOCAL, FeatureDirectionKind.OUT);

        // WHEN analyzing the inherited parameter without changing the model.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN conjugation reverses the inherited direction: the local OUT parameter implicitly redefines the IN source.
        assertThat(dependents).containsExactly(local);
        assertThat(analysis.findDirectDependents(local)).isEmpty();
        assertThat(local.getOwnedRelationship()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a transitive diamond of owners, WHEN analyzing a parameter, THEN the implicit dependent is found once")
    void analyzeImplicitDiamond() {
        // GIVEN this KerML model:
        // behavior parent {
        //     in feature source;
        // }
        // behavior left :> parent;
        // behavior right :> parent;
        // behavior leaf :> left, right {
        //     in feature local;
        // }
        Type parent = this.addRootBehavior(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        Type left = this.addRootBehavior("left");
        Type right = this.addRootBehavior("right");
        Type leaf = this.addRootBehavior("leaf");
        this.specialize(left, parent);
        this.specialize(right, parent);
        this.specialize(leaf, left);
        this.specialize(leaf, right);
        Feature local = this.addParameter(leaf, LOCAL, FeatureDirectionKind.IN);

        // WHEN querying direct dependents of source.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN the implicit dependent reached through both branches appears only once.
        assertThat(dependents).containsExactly(local);
    }

    @Test
    @DisplayName("GIVEN cyclic specializing owners, WHEN analyzing a parameter, THEN traversal terminates and semantic cycle guards are respected")
    void analyzeImplicitCycle() {
        // GIVEN this intentionally cyclic KerML model; the parameters stay anonymous:
        // behavior first :> second {
        //     in feature;
        // }
        // behavior second :> first {
        //     in feature;
        // }
        // source denotes the anonymous parameter owned by first.
        Type first = this.addRootBehavior("first");
        Type second = this.addRootBehavior("second");
        this.specialize(first, second);
        this.specialize(second, first);
        Feature source = this.addParameter(first, null, FeatureDirectionKind.IN);
        this.addParameter(second, null, FeatureDirectionKind.IN);

        // WHEN querying direct dependents of source.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN the query terminates and the cyclic owners do not supply a valid implicit dependent.
        assertThat(dependents).isEmpty();
    }

    @Test
    @DisplayName("GIVEN incompatible directions and an explicit mapping to another position, WHEN analyzing a parameter, THEN position alone does not imply a dependency")
    void useSemanticParameterMatching() {
        // GIVEN this KerML model with a mismatched direction and an explicitly reordered parameter:
        // behavior parent {
        //     in feature source;
        //     in feature other;
        // }
        // behavior incompatible :> parent {
        //     out feature incompatibleInput;
        // }
        // behavior reordered :> parent {
        //     in feature local redefines parent::other;
        // }
        Type parent = this.addRootBehavior(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        Feature other = this.addParameter(parent, "other", FeatureDirectionKind.IN);
        Type incompatible = this.addRootBehavior("incompatible");
        this.specialize(incompatible, parent);
        this.addParameter(incompatible, "incompatibleInput", FeatureDirectionKind.OUT);
        Type reordered = this.addRootBehavior("reordered");
        this.specialize(reordered, parent);
        Feature local = this.addParameter(reordered, LOCAL, FeatureDirectionKind.IN);
        this.redefine(local, other);

        // WHEN querying direct dependents of source.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN neither the incompatible parameter nor the explicitly reordered parameter depends on source.
        assertThat(dependents).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an unresolved or absent dependent endpoint, WHEN querying direct dependents, THEN neither unusable endpoint is returned")
    void ignoreUnusableDependents() {
        // GIVEN this initial SysML model:
        // part source;
        // Two malformed relationships are then constructed through EMF, without a valid textual equivalent:
        // one has no redefining feature; the other references an unresolved proxy at missing.sysml#feature.
        Feature source = this.addRootFeature(SOURCE);
        Redefinition incomplete = SysmlFactory.eINSTANCE.createRedefinition();
        incomplete.setRedefinedFeature(source);
        this.resource.getContents().add(incomplete);
        Feature proxy = SysmlFactory.eINSTANCE.createFeature();
        ((InternalEObject) proxy).eSetProxyURI(URI.createURI("missing.sysml#feature"));
        this.redefine(proxy, source);
        this.resource.getContents().add(proxy.getOwnedRelationship().getFirst());

        // WHEN querying direct dependents of source.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN neither malformed relationship contributes a dependent.
        assertThat(dependents).isEmpty();
    }

    @Test
    @DisplayName("GIVEN a disconnected branch, WHEN querying direct dependents, THEN neither its contents nor its parameters are traversed")
    void doNotTraverseIndependentBranch() {
        // GIVEN this KerML model:
        // behavior independent {
        //     in feature independentInput;
        // }
        // behavior parent {
        //     in feature source;
        // }
        // behavior child :> parent {
        //     in feature local;
        // }
        // A test guard rejects any traversal of independent after the model has been indexed.
        UnvisitedBehavior independent = new UnvisitedBehavior();
        independent.setDeclaredName("independent");
        this.resource.getContents().add(independent);
        this.addParameter(independent, "independentInput", FeatureDirectionKind.IN);
        Type parent = this.addRootBehavior(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        Type child = this.addRootBehavior(CHILD);
        this.specialize(child, parent);
        Feature local = this.addParameter(child, LOCAL, FeatureDirectionKind.IN);
        independent.rejectTraversal = true;

        // WHEN querying direct dependents of source.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> dependents = analysis.findDirectDependents(source);

        // THEN the implicit dependent is found without inspecting the independent behavior.
        assertThat(dependents).containsExactly(local);
    }

    @Test
    @DisplayName("GIVEN a chain mixing explicit and implicit links, WHEN querying each feature, THEN one analysis finds each direct link")
    void analyzeMixedChain() {
        // GIVEN this KerML model combining positional and explicit redefinitions:
        // behavior parent {
        //     in feature source;
        // }
        // behavior child :> parent {
        //     in feature implicitLocal;
        // }
        // behavior other {
        //     in feature explicitLocal redefines child::implicitLocal;
        // }
        // behavior last :> other {
        //     in feature terminal;
        // }
        Type parent = this.addRootBehavior(PARENT);
        Feature source = this.addParameter(parent, SOURCE, FeatureDirectionKind.IN);
        Type child = this.addRootBehavior(CHILD);
        this.specialize(child, parent);
        Feature implicit = this.addParameter(child, "implicitLocal", FeatureDirectionKind.IN);
        Type other = this.addRootBehavior("other");
        Feature explicit = this.addParameter(other, "explicitLocal", FeatureDirectionKind.IN);
        this.redefine(explicit, implicit);
        Type last = this.addRootBehavior("last");
        this.specialize(last, other);
        Feature terminal = this.addParameter(last, "terminal", FeatureDirectionKind.IN);

        // WHEN querying each parameter with the same analysis.
        FeatureDependencyAnalysis analysis = new FeatureDependencyAnalysis();
        Set<Feature> sourceDependents = analysis.findDirectDependents(source);
        Set<Feature> implicitDependents = analysis.findDirectDependents(implicit);
        Set<Feature> explicitDependents = analysis.findDirectDependents(explicit);
        Set<Feature> terminalDependents = analysis.findDirectDependents(terminal);

        // THEN each query finds the next parameter, and the final parameter has no dependent.
        assertThat(sourceDependents).containsExactly(implicit);
        assertThat(implicitDependents).containsExactly(explicit);
        assertThat(explicitDependents).containsExactly(terminal);
        assertThat(terminalDependents).isEmpty();
    }

    /**
     * Adds this SysML declaration to model.sysml:
     * <pre>
     * action def $name;
     * </pre>
     * No parameters or specializations are created; callers add the relationships exercised by their test.
     *
     * @param name
     *            the declared name represented by $name
     * @return the new action definition at the resource root
     */
    private ActionDefinition addRootActionDefinition(String name) {
        ActionDefinition definition = SysmlFactory.eINSTANCE.createActionDefinition();
        definition.setDeclaredName(name);
        this.resource.getContents().add(definition);
        return definition;
    }

    /**
     * Adds this SysML declaration to model.sysml:
     * <pre>
     * action $name;
     * </pre>
     * No parameters, typing or other specializations are created.
     *
     * @param name
     *            the declared name represented by $name
     * @return the new action usage at the resource root
     */
    private ActionUsage addRootActionUsage(String name) {
        ActionUsage usage = SysmlFactory.eINSTANCE.createActionUsage();
        usage.setDeclaredName(name);
        this.resource.getContents().add(usage);
        return usage;
    }

    /**
     * Adds this SysML declaration to model.sysml:
     * <pre>
     * part $name;
     * </pre>
     *
     * @param name
     *            the declared name represented by $name
     * @return the new feature at the resource root
     */
    private Feature addRootFeature(String name) {
        Feature feature = SysmlFactory.eINSTANCE.createPartUsage();
        feature.setDeclaredName(name);
        this.resource.getContents().add(feature);
        return feature;
    }

    /**
     * Adds this KerML declaration to model.sysml:
     * <pre>
     * behavior $name;
     * </pre>
     *
     * @param name
     *            the declared name represented by $name
     * @return the new behavior at the resource root
     */
    private Type addRootBehavior(String name) {
        Type type = SysmlFactory.eINSTANCE.createBehavior();
        type.setDeclaredName(name);
        this.resource.getContents().add(type);
        return type;
    }

    /**
     * Adds this programmatic containment fragment:
     * <pre>
     * $owner
     *     OwningMembership
     *         $member
     * </pre>
     * The existing member is moved out of its previous containment, if any; its other properties are unchanged.
     *
     * @param owner
     *            the existing element represented by $owner
     * @param member
     *            the existing element represented by $member
     */
    private void addMember(Element owner, Element member) {
        OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(member);
    }

    /**
     * Adds a plain Feature using this KerML declaration inside the existing $owner:
     * <pre>
     * $direction feature $name;
     * </pre>
     * A null name omits $name, creating an anonymous parameter. No value or explicit specialization is created.
     *
     * @param owner
     *            the existing type represented by $owner
     * @param name
     *            the declared name represented by $name, or null for an anonymous parameter
     * @param direction
     *            the parameter direction represented by $direction
     * @return the new parameter
     */
    private Feature addParameter(Type owner, String name, FeatureDirectionKind direction) {
        Feature feature = SysmlFactory.eINSTANCE.createFeature();
        feature.setDeclaredName(name);
        feature.setDirection(direction);
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(feature);
        return feature;
    }

    /**
     * Adds this programmatic abstract relationship between existing features:
     * <pre>
     * $local
     *     Redefinition(redefiningFeature = $local, redefinedFeature = $source)
     * </pre>
     *
     * @param local
     *            the existing redefining feature represented by $local
     * @param source
     *            the existing redefined feature represented by $source
     */
    private void redefine(Feature local, Feature source) {
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        local.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(local);
        redefinition.setRedefinedFeature(source);
    }

    /**
     * Adds this programmatic abstract relationship between existing types:
     * <pre>
     * $local
     *     Specialization(specific = $local, general = $source)
     * </pre>
     *
     * @param local
     *            the existing specializing type represented by $local
     * @param source
     *            the existing general type represented by $source
     */
    private void specialize(Type local, Type source) {
        Specialization specialization = SysmlFactory.eINSTANCE.createSpecialization();
        local.getOwnedRelationship().add(specialization);
        specialization.setSpecific(local);
        specialization.setGeneral(source);
    }

    /**
     * Detects global business traversal after the inverse-reference adapter has indexed the model.
     *
     * @author Arthur Daussy
     */
    private static final class UnvisitedBehavior extends BehaviorImpl {

        private boolean rejectTraversal;

        @Override
        public EList<EObject> eContents() {
            assertThat(this.rejectTraversal).as("Independent contents must not be traversed").isFalse();
            return super.eContents();
        }

        @Override
        public EList<Feature> getOwnedFeature() {
            assertThat(this.rejectTraversal).as("Independent parameters must not be inspected").isFalse();
            return super.getOwnedFeature();
        }
    }
}
