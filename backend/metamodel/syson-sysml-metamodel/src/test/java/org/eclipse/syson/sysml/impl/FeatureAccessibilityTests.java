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
package org.eclipse.syson.sysml.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;

import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureChaining;
import org.eclipse.syson.sysml.LibraryPackage;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.TypeFeaturing;
import org.eclipse.syson.sysml.util.LibraryNamespaceProvider;
import org.eclipse.syson.sysml.util.ModelBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks ordinary feature domains from KerML 1.0, sections 8.3.3.3.4 and 8.3.3.3.10.
 * Variable domains and the additional compatibility of snapshot features are outside this test scope.
 *
 * @author adaussy
 */
public class FeatureAccessibilityTests {

    private static final String LOCAL = "local";

    private static final String TARGET = "target";

    @Test
    @DisplayName("GIVEN unrelated domains, WHEN checking accessibility, THEN neither domain can access the other's feature")
    public void canAccessDistinctDomains() {
        // GIVEN (KerML domain notation)
        // type A;
        // type B;
        //
        // feature local featured by A;
        // feature target featured by B;
        Type first = SysmlFactory.eINSTANCE.createType();
        Type second = SysmlFactory.eINSTANCE.createType();
        Feature local = this.createFeature(first);
        Feature target = this.createFeature(second);

        // WHEN checking both directions without a specialization connecting the domains.
        boolean forward = local.canAccess(target);
        boolean backward = target.canAccess(local);

        // THEN compatible value types are irrelevant: accessibility depends on featuring types.
        assertThat(forward).isFalse();
        assertThat(backward).isFalse();
    }

    @Test
    @DisplayName("GIVEN a domain cycle, WHEN checking accessibility, THEN traversal terminates and still examines an accessible exit")
    public void canAccessFeaturingCycle() {
        // GIVEN (KerML domain notation)
        // type Context;
        // type Unrelated;
        //
        // feature first featured by second;
        // feature second featured by first, Context;
        // feature local featured by first;
        // feature target featured by Context;
        // feature inaccessible featured by Unrelated;
        //
        // Context is an exit from the deliberately cyclic first/second domain graph.
        Type context = SysmlFactory.eINSTANCE.createType();
        Feature first = this.createFeature();
        Feature second = this.createFeature(first, context);
        this.addFeaturingType(first, second);
        Feature local = this.createFeature(first);
        Feature target = this.createFeature(context);
        Feature inaccessible = this.createFeature(SysmlFactory.eINSTANCE.createType());

        // WHEN following the indirect domains, including the back edge to the already visited feature.
        boolean accessible = local.canAccess(target);
        boolean rejected = local.canAccess(inaccessible);

        // THEN a cycle neither hides a valid branch nor makes an unrelated target accessible.
        assertThat(accessible).isTrue();
        assertThat(rejected).isFalse();
    }

    @Test
    @DisplayName("GIVEN an implicit Anything domain, WHEN checking accessibility, THEN global features remain accessible without libraries")
    public void canAccessImplicitAnything() {
        // GIVEN (KerML domain notation)
        // type Context;
        //
        // feature global;
        // feature otherGlobal;
        // feature local featured by Context;
        //
        // A feature with no featuring type has the implicit domain Base::Anything (KerML 8.3.3.3.4).
        Feature global = this.createFeature();
        Feature otherGlobal = this.createFeature();
        Feature local = this.createFeature(SysmlFactory.eINSTANCE.createType());

        // WHEN checking an implicit global domain without loading the semantic library.
        boolean localToGlobal = local.canAccess(global);
        boolean globalToGlobal = global.canAccess(otherGlobal);
        boolean globalToLocal = global.canAccess(local);

        // THEN global targets are accessible, while a global feature cannot access a narrower unrelated domain.
        assertThat(localToGlobal).isTrue();
        assertThat(globalToGlobal).isTrue();
        assertThat(globalToLocal).isFalse();
    }

    @Test
    @DisplayName("GIVEN an explicit Anything domain, WHEN checking accessibility, THEN explicit and implicit global domains agree")
    public void canAccessExplicitAnything() {
        // GIVEN a minimal library fixture, using KerML domain notation:
        // library package Base {
        //     type Anything;
        //
        //     feature explicit featured by Anything;
        //     feature implicit;
        // }
        ModelBuilder builder = new ModelBuilder();
        Namespace root = builder.createRootNamespace();
        LibraryPackage base = builder.createInWithName(LibraryPackage.class, root, "Base");
        Type anything = builder.createInWithName(Type.class, base, "Anything");
        Feature explicit = builder.createInWithName(Feature.class, base, "explicit");
        this.addFeaturingType(explicit, anything);
        Feature implicit = builder.createInWithName(Feature.class, base, "implicit");

        // WHEN resolving Base::Anything through the existing library provider, without mocking resolution.
        Type resolved = new LibraryNamespaceProvider(implicit).getNamespaceFromLibrary("Base::Anything", Type.class);
        boolean implicitToExplicit = implicit.canAccess(explicit);
        boolean explicitToImplicit = explicit.canAccess(implicit);

        // THEN the explicit library type and an absent featuring type represent the same domain.
        assertThat(resolved).isNotNull();
        assertThat(resolved).isSameAs(anything);
        assertThat(implicitToExplicit).isTrue();
        assertThat(explicitToImplicit).isTrue();
    }

    @Test
    @DisplayName("GIVEN an intermediate feature without a domain, WHEN checking accessibility, THEN its indirect Anything domain is considered")
    public void canAccessIndirectAnything() {
        // GIVEN (KerML domain notation)
        // type Context;
        //
        // feature intermediate;
        // feature local featured by intermediate;
        // feature global;
        // feature restricted featured by Context;
        Feature intermediate = this.createFeature();
        Feature local = this.createFeature(intermediate);
        Feature global = this.createFeature();
        Feature restricted = this.createFeature(SysmlFactory.eINSTANCE.createType());

        // WHEN reaching an intermediate feature that is implicitly featured by Anything.
        boolean accessible = local.canAccess(global);
        boolean rejected = local.canAccess(restricted);

        // THEN the implicit ancestor grants global access without granting access to every narrower domain.
        assertThat(accessible).isTrue();
        assertThat(rejected).isFalse();
    }

    @Test
    @DisplayName("GIVEN nested featuring domains, WHEN checking accessibility, THEN an outer domain is reachable")
    public void canAccessIndirectDomain() {
        // GIVEN (KerML domain notation)
        // type Context;
        //
        // feature outer featured by Context;
        // feature inner featured by outer;
        // feature local featured by inner;
        // feature target featured by Context;
        Type context = SysmlFactory.eINSTANCE.createType();
        Feature outer = this.createFeature(context);
        Feature inner = this.createFeature(outer);
        Feature local = this.createFeature(inner);
        Feature target = this.createFeature(context);

        // WHEN the target is not featured within inner, but within the outermost context.
        boolean accessible = local.canAccess(target);

        // THEN all indirect featuring types are searched, without changing the stored graph.
        assertThat(accessible).isTrue();
        assertThat(local.getFeaturingType()).containsExactly(inner);
    }

    @Test
    @DisplayName("GIVEN intersected target domains, WHEN checking accessibility, THEN all target domains must be compatible with one source context")
    public void canAccessIntersectedDomains() {
        // GIVEN (KerML domain notation; classifiers are represented by PartDefinitions in the fixture)
        // classifier A;
        // classifier B;
        // classifier AB :> A, B;
        //
        // feature target featured by A, B;
        // feature partial featured by A;
        // feature complete featured by AB;
        // feature split featured by A, B;
        ModelBuilder builder = new ModelBuilder();
        PartDefinition first = builder.create(PartDefinition.class);
        PartDefinition second = builder.create(PartDefinition.class);
        PartDefinition intersection = builder.create(PartDefinition.class);
        builder.addSubclassification(intersection, first);
        builder.addSubclassification(intersection, second);
        Feature target = this.createFeature(first, second);
        Feature partial = this.createFeature(first);
        Feature complete = this.createFeature(intersection);
        Feature split = this.createFeature(first, second);

        // WHEN checking a partial context, a common specializing context, and two separate candidate contexts.
        boolean partialAccess = partial.canAccess(target);
        boolean completeAccess = complete.canAccess(target);
        boolean splitAccess = split.canAccess(target);

        // THEN the exists(context)/forAll(target domains) quantifiers must not be reversed or merged.
        assertThat(partialAccess).isFalse();
        assertThat(completeAccess).isTrue();
        assertThat(splitAccess).isFalse();
    }

    @Test
    @DisplayName("GIVEN several source domains, WHEN checking accessibility, THEN one compatible domain is sufficient")
    public void canAccessOneOfSeveralDomains() {
        // GIVEN (KerML domain notation)
        // type Unrelated;
        // type Context;
        //
        // feature local featured by Unrelated, Context;
        // feature target featured by Context;
        Type context = SysmlFactory.eINSTANCE.createType();
        Feature local = this.createFeature(SysmlFactory.eINSTANCE.createType(), context);
        Feature target = this.createFeature(context);

        // WHEN the first domain is incompatible but the next domain is compatible.
        boolean accessible = local.canAccess(target);

        // THEN accessibility requires at least one matching context, not every source domain.
        assertThat(accessible).isTrue();
    }

    @Test
    @DisplayName("GIVEN features sharing a domain, WHEN checking accessibility, THEN access is allowed without an explicit redefinition")
    public void canAccessSameDomain() {
        // GIVEN (KerML domain notation)
        // type Context;
        //
        // feature local featured by Context;
        // feature target featured by Context;
        Type context = SysmlFactory.eINSTANCE.createType();
        Feature local = this.createFeature(context);
        Feature target = this.createFeature(context);

        // WHEN applying the language operation independently of a Redefinition relationship.
        boolean accessible = local.canAccess(target);

        // THEN accessibility describes a domain relationship and does not require an existing redefinition.
        assertThat(accessible).isTrue();
    }

    @Test
    @DisplayName("GIVEN a specializing domain, WHEN removing inheritance, THEN an inherited target becomes inaccessible")
    public void canAccessSpecializingDomain() {
        // GIVEN
        // part def Base {
        //     attribute speed;
        // }
        //
        // part def Derived :> Base {
        //     attribute local;
        // }
        ModelBuilder builder = new ModelBuilder();
        PartDefinition base = builder.create(PartDefinition.class);
        PartDefinition derived = builder.create(PartDefinition.class);
        builder.addSubclassification(derived, base);
        Feature local = builder.createIn(Feature.class, derived);
        Feature target = builder.createIn(Feature.class, base);
        boolean before = local.canAccess(target);
        boolean reverse = target.canAccess(local);

        // WHEN removing the actual specialization, without recreating the validator or the features.
        derived.getOwnedRelationship().clear();
        boolean after = local.canAccess(target);

        // THEN access follows the specialization direction and observes subsequent model changes.
        assertThat(before).isTrue();
        assertThat(reverse).isFalse();
        assertThat(after).isFalse();
    }

    @Test
    @DisplayName("GIVEN incomplete direct featuring, WHEN checking access, THEN it grants no implicit Anything domain and preserves complete domains")
    public void canAccessWithIncompleteDirectFeaturing() {
        // GIVEN (KerML abstract syntax, with an additional unset TypeFeaturing target on local)
        // type Context;
        // feature local;
        // feature global;
        // feature target featured by Context;
        ModelBuilder builder = new ModelBuilder();
        Type context = builder.createInWithName(Type.class, null, "Context");
        Feature local = this.createFeature((Type) null);
        local.setDeclaredName(LOCAL);
        Feature global = this.createFeature();
        global.setDeclaredName("global");
        Feature target = this.createFeature(context);
        target.setDeclaredName(TARGET);

        // WHEN checking the incomplete domain, then adding a complete domain to the same feature.
        boolean globalAccess = local.canAccess(global);
        boolean restrictedAccess = local.canAccess(target);
        this.addFeaturingType(local, context);
        boolean completeDomainAccess = local.canAccess(target);

        // THEN an unset domain never implies Anything and does not hide a complete compatible domain.
        assertThat(globalAccess).isFalse();
        assertThat(restrictedAccess).isFalse();
        assertThat(completeDomainAccess).isTrue();
    }

    @Test
    @DisplayName("GIVEN incomplete indirect featuring, WHEN checking access, THEN unset ancestors are skipped and complete ancestors remain accessible")
    public void canAccessWithIncompleteIndirectFeaturing() {
        // GIVEN (KerML abstract syntax, with an additional unset TypeFeaturing target on outer)
        // type Context;
        // feature outer;
        // feature local featured by outer;
        // feature target featured by Context;
        ModelBuilder builder = new ModelBuilder();
        Type context = builder.createInWithName(Type.class, null, "Context");
        Feature outer = this.createFeature((Type) null);
        outer.setDeclaredName("outer");
        Feature local = this.createFeature(outer);
        local.setDeclaredName(LOCAL);
        Feature target = this.createFeature(context);
        target.setDeclaredName(TARGET);

        // WHEN traversing the incomplete ancestor, then adding a complete domain to that ancestor.
        boolean incompleteAccess = local.canAccess(target);
        this.addFeaturingType(outer, context);
        boolean completeAncestorAccess = local.canAccess(target);

        // THEN traversal terminates without granting access until a compatible ancestor domain exists.
        assertThat(incompleteAccess).isFalse();
        assertThat(completeAncestorAccess).isTrue();
    }

    @Test
    @DisplayName("GIVEN a two-feature chaining cycle, WHEN deriving domains, THEN each feature contributes its explicit and implicit domains once")
    public void canAccessThroughCyclicFeatureChaining() {
        // GIVEN (KerML)
        // type Explicit;
        // type Unrelated;
        // type A {
        //     feature a featured by Explicit;
        // }
        // type B {
        //     feature b;
        //     feature target;
        // }
        // feature inaccessible featured by Unrelated;
        ModelBuilder builder = new ModelBuilder();
        Type explicit = builder.createInWithName(Type.class, null, "Explicit");
        Type unrelated = builder.createInWithName(Type.class, null, "Unrelated");
        Type ownerA = builder.createInWithName(Type.class, null, "A");
        Type ownerB = builder.createInWithName(Type.class, null, "B");
        Feature a = builder.createInWithName(Feature.class, ownerA, "a");
        this.addFeaturingType(a, explicit);
        Feature b = builder.createInWithName(Feature.class, ownerB, "b");
        Feature target = builder.createInWithName(Feature.class, ownerB, TARGET);
        Feature inaccessible = this.createFeature(unrelated);
        inaccessible.setDeclaredName("inaccessible");
        // The abstract syntax adds the malformed first-chain cycle a -> b -> a.
        FeatureChaining aToB = SysmlFactory.eINSTANCE.createFeatureChaining();
        aToB.setChainingFeature(b);
        a.getOwnedRelationship().add(aToB);
        FeatureChaining bToA = SysmlFactory.eINSTANCE.createFeatureChaining();
        bToA.setChainingFeature(a);
        b.getOwnedRelationship().add(bToA);

        // WHEN deriving domains from both entry points and checking access through the cycle.
        assertThat(a.getFeaturingType()).containsExactly(explicit, ownerB, ownerA);
        assertThat(b.getFeaturingType()).containsExactly(explicit, ownerA, ownerB);
        boolean accessible = a.canAccess(target);
        boolean rejected = a.canAccess(inaccessible);

        // THEN the back edge is skipped without hiding a valid domain or granting unrelated access.
        assertThat(accessible).isTrue();
        assertThat(rejected).isFalse();
        // A subsequent query must be independent of earlier traversals.
        assertThat(a.getFeaturingType()).containsExactly(explicit, ownerB, ownerA);
    }

    @Test
    @DisplayName("GIVEN self-referencing feature chaining, WHEN deriving domains, THEN its owning domain remains accessible")
    public void canAccessThroughSelfReferencingFeatureChaining() {
        // GIVEN (KerML)
        // type Context {
        //     feature local;
        //     feature target;
        // }
        ModelBuilder builder = new ModelBuilder();
        Type context = builder.createInWithName(Type.class, null, "Context");
        Feature local = builder.createInWithName(Feature.class, context, LOCAL);
        Feature target = builder.createInWithName(Feature.class, context, TARGET);
        // The abstract syntax adds the malformed first-chain edge local -> local.
        FeatureChaining selfChaining = SysmlFactory.eINSTANCE.createFeatureChaining();
        selfChaining.setChainingFeature(local);
        local.getOwnedRelationship().add(selfChaining);

        // WHEN deriving the self-referencing feature's domain and checking access.
        boolean accessible = local.canAccess(target);

        // THEN the self edge contributes no duplicate domain and preserves access through Context.
        assertThat(local.getFeaturingType()).containsExactly(context);
        assertThat(accessible).isTrue();
    }

    @Test
    @DisplayName("GIVEN intersected domains, WHEN checking a compatible context, THEN its specialization closure is computed once")
    public void canAccessIntersectedDomainsWithOneSupertypeTraversal() {
        // GIVEN (KerML domain notation)
        // classifier A;
        // classifier B;
        // classifier Combined :> A, B;
        // feature local featured by Combined;
        // feature target featured by A, B;
        ModelBuilder builder = new ModelBuilder();
        PartDefinition first = builder.createInWithName(PartDefinition.class, null, "A");
        PartDefinition second = builder.createInWithName(PartDefinition.class, null, "B");
        // Spy on the real metamodel operation to count inheritance traversals without timing assertions.
        PartDefinition combined = spy(builder.createInWithName(PartDefinition.class, null, "Combined"));
        builder.addSubclassification(combined, first);
        builder.addSubclassification(combined, second);
        Feature local = this.createFeature(combined);
        local.setDeclaredName(LOCAL);
        Feature target = this.createFeature(first, second);
        target.setDeclaredName(TARGET);

        // WHEN checking both target domains against the same candidate context.
        boolean accessible = local.canAccess(target);

        // THEN accessibility succeeds with a single computation of Combined's supertype closure.
        assertThat(accessible).isTrue();
        verify(combined, times(1)).allSupertypes();
    }

    @Test
    @DisplayName("GIVEN a conjugated context, WHEN checking intersected domains, THEN specialization uses the original type")
    public void canAccessIntersectedDomainsThroughConjugation() {
        // GIVEN (KerML abstract syntax, with a conjugation from Conjugated to Original)
        // classifier Parent;
        // classifier Original :> Parent;
        // classifier Conjugated;
        // feature local featured by Conjugated;
        // feature target featured by Original, Parent;
        // feature restricted featured by Conjugated, Parent;
        ModelBuilder builder = new ModelBuilder();
        PartDefinition parent = builder.createInWithName(PartDefinition.class, null, "Parent");
        PartDefinition original = builder.createInWithName(PartDefinition.class, null, "Original");
        builder.addSubclassification(original, parent);
        PartDefinition conjugated = builder.createInWithName(PartDefinition.class, null, "Conjugated");
        Conjugation conjugation = this.addConjugation(conjugated, original);
        Feature local = this.createFeature(conjugated);
        local.setDeclaredName(LOCAL);
        Feature target = this.createFeature(original, parent);
        target.setDeclaredName(TARGET);
        Feature restricted = this.createFeature(conjugated, parent);
        restricted.setDeclaredName("restricted");

        // WHEN checking domains that require the original type or the conjugated type.
        boolean originalAccess = local.canAccess(target);
        boolean conjugateAccess = local.canAccess(restricted);

        // THEN the original specializes itself and Parent, while it does not specialize Conjugated.
        assertThat(originalAccess).isTrue();
        assertThat(conjugateAccess).isFalse();
        assertThat(conjugated.specializes(parent)).isTrue();

        // WHEN the existing conjugation loses its original type.
        conjugation.setOriginalType(null);

        // THEN an incomplete conjugation supplies no specialization context.
        assertThat(local.canAccess(target)).isFalse();
        assertThat(conjugated.specializes(parent)).isFalse();
    }

    @Test
    @DisplayName("GIVEN a cycle of conjugations, WHEN checking accessibility and specialization, THEN the cycle grants neither")
    public void rejectCyclicConjugation() {
        // GIVEN
        // part def A {
        //     attribute local;
        // }
        // part def B {
        //     attribute target;
        // }
        ModelBuilder builder = new ModelBuilder();
        PartDefinition a = builder.createInWithName(PartDefinition.class, null, "A");
        PartDefinition b = builder.createInWithName(PartDefinition.class, null, "B");
        Feature local = builder.createInWithName(AttributeUsage.class, a, LOCAL);
        Feature target = builder.createInWithName(AttributeUsage.class, b, TARGET);
        // The abstract syntax adds the malformed cycle A -> B -> A and requires target to be featured by both B and A.
        this.addConjugation(a, b);
        this.addConjugation(b, a);
        this.addFeaturingType(target, a);

        // WHEN checking both target domains and asking directly whether A specializes B.
        boolean accessible = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> local.canAccess(target));
        boolean specializes = a.specializes(b);

        // THEN neither check can resolve an original type from the cycle.
        assertThat(accessible).isFalse();
        assertThat(specializes).isFalse();
    }

    /**
     * Adds a conjugation between existing types. In this abstract-syntax representation, the arrow points from the owning
     * type to the type that supplies its specialization context.
     *
     * <pre>
     * {conjugated} -&gt; {original}
     * </pre>
     *
     * @param conjugated the existing type playing the role of {@code Conjugated}
     * @param original the existing type playing the role of {@code Original}
     * @return the stored conjugation relationship
     */
    private Conjugation addConjugation(Type conjugated, Type original) {
        Conjugation conjugation = SysmlFactory.eINSTANCE.createConjugation();
        conjugation.setConjugatedType(conjugated);
        conjugation.setOriginalType(original);
        conjugated.getOwnedRelationship().add(conjugation);
        return conjugation;
    }

    private void addFeaturingType(Feature feature, Type domain) {
        TypeFeaturing featuring = SysmlFactory.eINSTANCE.createTypeFeaturing();
        featuring.setFeatureOfType(feature);
        featuring.setFeaturingType(domain);
        feature.getOwnedRelationship().add(featuring);
    }

    private Feature createFeature(Type... domains) {
        Feature feature = SysmlFactory.eINSTANCE.createFeature();
        for (Type domain : domains) {
            this.addFeaturingType(feature, domain);
        }
        return feature;
    }
}
