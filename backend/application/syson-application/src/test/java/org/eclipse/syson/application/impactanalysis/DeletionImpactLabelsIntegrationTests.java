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
package org.eclipse.syson.application.impactanalysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.change.ChangeDescription;
import org.eclipse.emf.ecore.change.util.ChangeRecorder;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.ILabelService;
import org.eclipse.sirius.components.datatree.DataTreeNode;
import org.eclipse.sirius.web.application.editingcontext.EditingContext;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.services.DeleteService;
import org.eclipse.syson.services.api.IDeletionMessageService;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralBoolean;
import org.eclipse.syson.sysml.LiteralExpression;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.LiteralRational;
import org.eclipse.syson.sysml.LiteralString;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.tree.impactanalysis.services.SysONChangeDescriptionDataTreeProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Exercises deletion labels with the application's services and an isolated in-memory model.
 *
 * @author Obeo
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class DeletionImpactLabelsIntegrationTests extends AbstractIntegrationTests {

    @Autowired
    private SysONChangeDescriptionDataTreeProvider provider;

    @Autowired
    private IIdentityService identityService;

    @Autowired
    private ILabelService labelService;

    private final AdapterFactoryEditingDomain domain = new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack());

    private final EditingContext editingContext = new EditingContext(UUID.randomUUID().toString(), this.domain, Map.of(), List.of());

    @ParameterizedTest
    @CsvSource(value = { "vehicle,v,vehicle", "vehicle,NULL,vehicle", "NULL,v,v", "' ',v,v", "NULL,NULL,<PartUsage#2>", "' ',' ',<PartUsage#2>" }, nullValues = "NULL")
    @DisplayName("GIVEN a part with optional declared names, WHEN deleting it, THEN the label prioritizes its declared name, short name and original position")
    public void identifyDeletedMember(String declaredName, String declaredShortName, String expectedLabel) {
        // GIVEN this SysML model; ${names} is the optional <declaredShortName> declaredName clause from the parameters:
        // package Example {
        //     part first;
        //     attribute a;
        //     part ${names};
        // }
        // NULL omits a name; blank values are assigned programmatically to exercise incomplete models.
        PartUsage first = SysmlFactory.eINSTANCE.createPartUsage();
        first.setDeclaredName("first");
        Element a = SysmlFactory.eINSTANCE.createAttributeUsage();
        a.setDeclaredName("a");
        PartUsage vehicle = SysmlFactory.eINSTANCE.createPartUsage();
        vehicle.setDeclaredName(declaredName);
        vehicle.setDeclaredShortName(declaredShortName);
        Package example = this.createPackage(first, a, vehicle);

        // WHEN deleting the last part, its membership is detached before the report is constructed.
        ChangeDescription changes = this.recordDeletion(vehicle);
        assertThat(vehicle.getOwner()).isNull();
        List<DataTreeNode> removals = this.getRemovalNodes(changes);

        // THEN the label identifies the part and the deleted membership, keeping the original icon and style.
        assertThat(removals).singleElement().satisfies(node -> {
            assertThat(node.parentId()).isEqualTo(this.identityService.getId(example));
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: OwningMembership (" + expectedLabel + ")");
            assertThat(node.label().styledStringFragments()).hasSize(1);
            assertThat(node.label().styledStringFragments().getFirst().styledStringFragmentStyle().getForegroundColor()).isEqualTo("#BB271A");
            assertThat(node.iconURLs()).anyMatch(icon -> icon.endsWith("/OwningMembership.svg"));
        });
        assertThat(example.getOwnedMember()).containsExactly(first, a);
        changes.applyAndReverse();
        assertThat(example.getOwnedMember()).containsExactly(first, a, vehicle);
        assertThat(vehicle.getDeclaredName()).isEqualTo(declaredName);
        assertThat(vehicle.getDeclaredShortName()).isEqualTo(declaredShortName);
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisplayName("GIVEN anonymous parts with distinguishable memberships, WHEN deleting two in either order, THEN each membership identifies its member's original position")
    public void preservePositionsAcrossMultipleDeletions(boolean reverseOrder) {
        // GIVEN this SysML model; second and third denote the two anonymous parts, in declaration order:
        // package Example {
        //     part first;
        //     attribute a;
        //     part;
        //     part;
        // }
        // EMF construction: second uses an OwningMembership and third a FeatureMembership, while both remain PartUsages.
        // This membership distinction identifies each removal without assigning names to the anonymous parts.
        PartUsage first = SysmlFactory.eINSTANCE.createPartUsage();
        first.setDeclaredName("first");
        Element a = SysmlFactory.eINSTANCE.createAttributeUsage();
        a.setDeclaredName("a");
        PartUsage second = SysmlFactory.eINSTANCE.createPartUsage();
        PartUsage third = SysmlFactory.eINSTANCE.createPartUsage();
        Package example = this.createPackage(first, a, second);
        OwningMembership secondMembership = second.getOwningMembership();
        FeatureMembership thirdMembership = SysmlFactory.eINSTANCE.createFeatureMembership();
        thirdMembership.getOwnedRelatedElement().add(third);
        example.getOwnedRelationship().add(thirdMembership);

        // WHEN both parts are deleted in one recorded operation, forward removal shifts the current list indices.
        Element[] deletionOrder = { second, third };
        if (reverseOrder) {
            deletionOrder = new Element[] { third, second };
        }
        ChangeDescription changes = this.recordDeletion(deletionOrder);
        List<DataTreeNode> removals = this.getRemovalNodes(changes);

        // THEN second retains rank 2 and third rank 3; swapping the ranks must fail even though both numbers remain present.
        // Named parts count toward positions, attributes do not, and membership kinds do not split the PartUsage ranking.
        assertThat(removals).satisfiesExactlyInAnyOrder(node -> {
            assertThat(node.parentId()).isEqualTo(this.identityService.getId(example));
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: OwningMembership (<PartUsage#2>)");
            assertThat(node.iconURLs()).isEqualTo(this.labelService.getImagePaths(secondMembership));
        }, node -> {
            assertThat(node.parentId()).isEqualTo(this.identityService.getId(example));
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: FeatureMembership (<PartUsage#3>)");
            assertThat(node.iconURLs()).isEqualTo(this.labelService.getImagePaths(thirdMembership));
        });
        assertThat(example.getOwnedMember()).containsExactly(first, a);
        changes.applyAndReverse();
        assertThat(example.getOwnedMember()).containsExactly(first, a, second, third);
        assertThat(second.getOwningMembership()).isSameAs(secondMembership);
        assertThat(third.getOwningMembership()).isSameAs(thirdMembership);
    }

    @Test
    @DisplayName("GIVEN an unnamed redefining part, WHEN deleting it, THEN its identifier does not depend on its inherited name")
    public void identifyDeletedMemberWithoutResolvingInheritedName() {
        // GIVEN this SysML model; unnamed denotes the second part, whose effective name is inherited from vehicle:
        // package Example {
        //     part vehicle;
        //     part redefines vehicle;
        // }
        PartUsage vehicle = SysmlFactory.eINSTANCE.createPartUsage();
        vehicle.setDeclaredName("vehicle");
        PartUsage unnamed = SysmlFactory.eINSTANCE.createPartUsage();
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        redefinition.setRedefinedFeature(vehicle);
        unnamed.getOwnedRelationship().add(redefinition);
        Package example = this.createPackage(vehicle, unnamed);
        assertThat(unnamed.getName()).isEqualTo("vehicle");

        // WHEN deleting the unnamed redefining part.
        ChangeDescription changes = this.recordDeletion(unnamed);

        // THEN the declared-name fallback remains deterministic without evaluating the redefinition graph.
        assertThat(this.getRemovalNodes(changes)).extracting(node -> node.label().toString()).containsExactly("ownedRelationship: OwningMembership (<PartUsage#2>)");
        assertThat(example.getOwnedMember()).containsExactly(vehicle);
    }

    @Test
    @DisplayName("GIVEN a part owned through a FeatureMembership, WHEN deleting it, THEN the label preserves the specific membership type")
    public void identifySpecializedMembership() {
        // GIVEN this SysML model; unnamed denotes the anonymous part:
        // package Example {
        //     part def Vehicle {
        //         part;
        //     }
        // }
        PartDefinition vehicle = SysmlFactory.eINSTANCE.createPartDefinition();
        vehicle.setDeclaredName("Vehicle");
        PartUsage unnamed = SysmlFactory.eINSTANCE.createPartUsage();
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        membership.getOwnedRelatedElement().add(unnamed);
        vehicle.getOwnedRelationship().add(membership);
        this.createPackage(vehicle);

        // WHEN deleting the nested part through the regular semantic deletion service.
        ChangeDescription changes = this.recordDeletion(unnamed);

        // THEN the original membership icon accompanies the part identifier and precise membership type.
        assertThat(this.getRemovalNodes(changes)).singleElement().satisfies(node -> {
            assertThat(node.parentId()).isEqualTo(this.identityService.getId(vehicle));
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: FeatureMembership (<PartUsage#1>)");
            assertThat(node.iconURLs()).isEqualTo(this.labelService.getImagePaths(membership));
        });
    }

    @Test
    @DisplayName("GIVEN unnamed redefinitions in two owners, WHEN deleting them together and previewing again after reordering, THEN positions belong to each owner and report")
    public void preservePositionsPerOwnerAndReport() {
        // GIVEN these SysML models; localLeft, localRight, localHead, localTail and localCenter denote the unnamed redefinitions:
        // impact-labels.sysml:
        // package Example {
        //     part left;
        //     part right;
        //     part redefines left;
        //     part redefines right;
        // }
        // other-impact-labels.sysml:
        // package Other {
        //     part head;
        //     part tail;
        //     part center;
        //     part redefines head;
        //     part redefines tail;
        //     part redefines center;
        // }
        PartUsage left = SysmlFactory.eINSTANCE.createPartUsage();
        left.setDeclaredName("left");
        PartUsage right = SysmlFactory.eINSTANCE.createPartUsage();
        right.setDeclaredName("right");
        PartUsage localLeft = this.createRedefiningPart(left);
        PartUsage localRight = this.createRedefiningPart(right);
        Package example = this.createPackage(left, right, localLeft, localRight);
        PartUsage head = SysmlFactory.eINSTANCE.createPartUsage();
        head.setDeclaredName("head");
        PartUsage tail = SysmlFactory.eINSTANCE.createPartUsage();
        tail.setDeclaredName("tail");
        PartUsage center = SysmlFactory.eINSTANCE.createPartUsage();
        center.setDeclaredName("center");
        PartUsage localHead = this.createRedefiningPart(head);
        PartUsage localTail = this.createRedefiningPart(tail);
        PartUsage localCenter = this.createRedefiningPart(center);
        Package other = this.createPackage(head, tail, center, localHead, localTail, localCenter);
        other.setDeclaredName("Other");
        other.eResource().setURI(URI.createURI("sirius:/other-impact-labels"));

        // WHEN all five redefinitions are deleted in one operation, interleaving their owners and reversing sibling order.
        ChangeDescription changes = this.recordDeletion(localRight, localCenter, localLeft, localTail, localHead);
        List<DataTreeNode> removals = this.getRemovalNodes(changes);

        // THEN the declared names of the retained parts count toward positions, but the owners' ranks remain independent.
        assertThat(removals).hasSize(5);
        assertThat(removals.stream().filter(node -> this.identityService.getId(example).equals(node.parentId())).map(node -> node.label().toString()).toList())
                .containsExactlyInAnyOrder("ownedRelationship: OwningMembership (<PartUsage#3>)", "ownedRelationship: OwningMembership (<PartUsage#4>)");
        assertThat(removals.stream().filter(node -> this.identityService.getId(other).equals(node.parentId())).map(node -> node.label().toString()).toList())
                .containsExactlyInAnyOrder("ownedRelationship: OwningMembership (<PartUsage#4>)", "ownedRelationship: OwningMembership (<PartUsage#5>)", "ownedRelationship: OwningMembership (<PartUsage#6>)");
        assertThat(example.getOwnedMember()).containsExactly(left, right);
        assertThat(other.getOwnedMember()).containsExactly(head, tail, center);
        changes.applyAndReverse();
        assertThat(example.getOwnedMember()).containsExactly(left, right, localLeft, localRight);
        assertThat(other.getOwnedMember()).containsExactly(head, tail, center, localHead, localTail, localCenter);

        // WHEN a subsequent preview deletes localLeft after moving its membership before left, its original rank is now 1.
        example.getOwnedRelationship().move(0, localLeft.getOwningMembership());
        ChangeDescription nextChanges = this.recordDeletion(localLeft);

        // THEN the next report uses the new containment order rather than positions computed for the preceding report.
        assertThat(this.getRemovalNodes(nextChanges)).singleElement().satisfies(node -> {
            assertThat(node.parentId()).isEqualTo(this.identityService.getId(example));
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: OwningMembership (<PartUsage#1>)");
        });
        nextChanges.applyAndReverse();
        assertThat(example.getOwnedMember()).containsExactly(localLeft, left, right, localRight);
    }

    @ParameterizedTest
    @CsvSource(value = { "vehicleMembership,NULL", "vehicle,NULL", "NULL,vm" }, nullValues = "NULL")
    @DisplayName("GIVEN a named owning membership, WHEN deleting its member, THEN the report shows both the membership label and the member identifier")
    public void identifyMemberOfNamedOwningMembership(String membershipName, String membershipShortName) {
        // GIVEN this SysML model:
        // package Example {
        //     part vehicle;
        // }
        // Its owning membership is assigned membershipName and membershipShortName programmatically; NULL omits a name.
        PartUsage vehicle = SysmlFactory.eINSTANCE.createPartUsage();
        vehicle.setDeclaredName("vehicle");
        Package example = this.createPackage(vehicle);
        OwningMembership vehicleMembership = vehicle.getOwningMembership();
        vehicleMembership.setDeclaredName(membershipName);
        vehicleMembership.setDeclaredShortName(membershipShortName);
        String membershipLabel = this.labelService.getStyledLabel(vehicleMembership).toString();

        // WHEN deleting vehicle through its named membership.
        ChangeDescription changes = this.recordDeletion(vehicle);

        // THEN both labels are displayed, including when the membership and its member share the name vehicle.
        assertThat(this.getRemovalNodes(changes)).singleElement().satisfies(node -> {
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: " + membershipLabel + " (vehicle)");
            assertThat(node.iconURLs()).isEqualTo(this.labelService.getImagePaths(vehicleMembership));
        });
        assertThat(example.getOwnedMember()).isEmpty();
        changes.applyAndReverse();
        assertThat(example.getOwnedMember()).containsExactly(vehicle);
        assertThat(vehicle.getOwningMembership()).isSameAs(vehicleMembership);
        assertThat(vehicleMembership.getDeclaredName()).isEqualTo(membershipName);
        assertThat(vehicleMembership.getDeclaredShortName()).isEqualTo(membershipShortName);
    }

    @ParameterizedTest
    @MethodSource("literalValues")
    @DisplayName("GIVEN an attribute initialized with a literal, WHEN deleting its value, THEN the report shows the literal value and preview rollback preserves it")
    public void identifyDeletedLiteralValue(LiteralExpression literal, String expectedValue) {
        // GIVEN this SysML model; ${expectedValue} is the literal notation supplied by the parameters:
        // package Example {
        //     attribute value = ${expectedValue};
        // }
        Element value = SysmlFactory.eINSTANCE.createAttributeUsage();
        value.setDeclaredName("value");
        this.createPackage(value);
        FeatureValue featureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        featureValue.getOwnedRelatedElement().add(literal);
        value.getOwnedRelationship().add(featureValue);

        // WHEN removing the initializer through semantic deletion, keeping the attribute.
        ChangeDescription changes = this.recordDeletion(featureValue);

        // THEN the value is displayed rather than the literal's metaclass or a positional identifier.
        assertThat(this.getRemovalNodes(changes)).singleElement().satisfies(node -> {
            assertThat(node.parentId()).isEqualTo(this.identityService.getId(value));
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: FeatureValue (" + expectedValue + ")");
            assertThat(node.iconURLs()).isEqualTo(this.labelService.getImagePaths(featureValue));
        });
        assertThat(value.getOwnedRelationship()).isEmpty();
        changes.applyAndReverse();
        assertThat(value.getOwnedRelationship()).containsExactly(featureValue);
        assertThat(featureValue.getOwnedRelatedElement()).containsExactly(literal);
    }

    @Test
    @DisplayName("GIVEN empty owning and non-owning memberships, WHEN deleting them, THEN the original technical labels and icons remain")
    public void preserveOtherMembershipLabels() {
        // GIVEN this SysML model:
        // package Example {
        //     part vehicle;
        //     alias vehicleAlias for vehicle;
        // }
        // An additional empty OwningMembership is constructed programmatically; it has no textual equivalent.
        PartUsage vehicle = SysmlFactory.eINSTANCE.createPartUsage();
        vehicle.setDeclaredName("vehicle");
        Package example = this.createPackage(vehicle);
        Membership vehicleAlias = SysmlFactory.eINSTANCE.createMembership();
        vehicleAlias.setMemberName("vehicleAlias");
        vehicleAlias.setMemberElement(vehicle);
        OwningMembership empty = SysmlFactory.eINSTANCE.createOwningMembership();
        example.getOwnedRelationship().addAll(List.of(vehicleAlias, empty));
        String aliasLabel = this.labelService.getStyledLabel(vehicleAlias).toString();
        String emptyLabel = this.labelService.getStyledLabel(empty).toString();

        // WHEN deleting the alias and the incomplete owning membership, keeping the referenced part.
        ChangeDescription changes = this.recordDeletion(vehicleAlias, empty);

        // THEN neither deletion is presented as deletion of vehicle.
        assertThat(this.getRemovalNodes(changes)).satisfiesExactlyInAnyOrder(node -> {
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: " + aliasLabel);
            assertThat(node.iconURLs()).isEqualTo(this.labelService.getImagePaths(vehicleAlias));
        }, node -> {
            assertThat(node.label().toString()).isEqualTo("ownedRelationship: " + emptyLabel);
            assertThat(node.iconURLs()).isEqualTo(this.labelService.getImagePaths(empty));
        });
        assertThat(example.getOwnedMember()).containsExactly(vehicle);
    }

    /**
     * Supplies these SysML literal fragments and their expected notation:
     * <pre>
     * 42
     * 2.5
     * true
     * false
     * "hello"
     * "a\"b\nc"
     * ""
     * *
     * </pre>
     *
     * @return the literal objects and corresponding textual values for the initializer tests
     */
    private static Stream<Arguments> literalValues() {
        LiteralInteger integer = SysmlFactory.eINSTANCE.createLiteralInteger();
        integer.setValue(42);
        LiteralRational rational = SysmlFactory.eINSTANCE.createLiteralRational();
        rational.setValue(2.5);
        LiteralBoolean trueLiteral = SysmlFactory.eINSTANCE.createLiteralBoolean();
        trueLiteral.setValue(true);
        LiteralBoolean falseLiteral = SysmlFactory.eINSTANCE.createLiteralBoolean();
        falseLiteral.setValue(false);
        LiteralString hello = SysmlFactory.eINSTANCE.createLiteralString();
        hello.setValue("hello");
        LiteralString escaped = SysmlFactory.eINSTANCE.createLiteralString();
        escaped.setValue("a\"b\nc");
        LiteralString empty = SysmlFactory.eINSTANCE.createLiteralString();
        empty.setValue("");
        return Stream.of(Arguments.of(integer, "42"), Arguments.of(rational, "2.5"), Arguments.of(trueLiteral, "true"), Arguments.of(falseLiteral, "false"),
                Arguments.of(hello, "\"hello\""), Arguments.of(escaped, "\"a\\\"b\\nc\""), Arguments.of(empty, "\"\""), Arguments.of(SysmlFactory.eINSTANCE.createLiteralInfinity(), "*"));
    }

    /**
     * Creates this SysML fragment in the test's editing context:
     * <pre>
     * package Example {
     *     ${members}
     * }
     * </pre>
     *
     * @param members
     *            the existing declarations substituted for ${members}, each attached through a new OwningMembership
     *            in argument order
     * @return the package containing the supplied declarations
     */
    private Package createPackage(Element... members) {
        Package example = SysmlFactory.eINSTANCE.createPackage();
        example.setDeclaredName("Example");
        for (Element member : members) {
            OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
            membership.getOwnedRelatedElement().add(member);
            example.getOwnedRelationship().add(membership);
        }
        Resource resource = new ResourceImpl(URI.createURI("sirius:/impact-labels"));
        resource.getContents().add(example);
        this.domain.getResourceSet().getResources().add(resource);
        return example;
    }

    /**
     * Creates this SysML declaration, without attaching it to an owner:
     * <pre>
     * part redefines ${redefinedPart};
     * </pre>
     * The declaration has no declared name or short name. The target part must be visible from its eventual owner.
     *
     * @param redefinedPart
     *            the non-null existing part whose declared name replaces ${redefinedPart} in the redefinition clause
     * @return the unnamed part with its explicit redefinition
     */
    private PartUsage createRedefiningPart(PartUsage redefinedPart) {
        PartUsage localPart = SysmlFactory.eINSTANCE.createPartUsage();
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        redefinition.setRedefinedFeature(redefinedPart);
        localPart.getOwnedRelationship().add(redefinition);
        return localPart;
    }

    /**
     * Records semantic deletion of the supplied elements in one change description. The model remains in the
     * resulting state so the report can be built; applying and reversing the returned changes restores it.
     *
     * @param elements
     *            the non-null array of non-null model elements on which deletion is invoked, in argument order
     * @return the recorded changes for the resulting model state
     */
    private ChangeDescription recordDeletion(Element... elements) {
        ChangeRecorder recorder = new ChangeRecorder();
        recorder.beginRecording(this.domain.getResourceSet().getResources());
        DeleteService deleteService = new DeleteService(new IFeedbackMessageService.NoOp(), mock(IDeletionMessageService.class));
        for (Element element : elements) {
            deleteService.deleteFromModel(element);
        }
        ChangeDescription changes = recorder.summarize();
        recorder.endRecording();
        recorder.dispose();
        return changes;
    }

    /**
     * Builds the impact report for the current model state and selects nodes marked as removals.
     *
     * @param changes
     *            the non-null recorded operation whose impact is displayed
     * @return the removal nodes in report order
     */
    private List<DataTreeNode> getRemovalNodes(ChangeDescription changes) {
        return this.provider.getDataTree(this.editingContext, changes).orElseThrow().nodes().stream()
                .filter(node -> node.endIconsURLs().stream().flatMap(List::stream).anyMatch(icon -> icon.endsWith("/FeatureDeletion.svg")))
                .toList();
    }
}
