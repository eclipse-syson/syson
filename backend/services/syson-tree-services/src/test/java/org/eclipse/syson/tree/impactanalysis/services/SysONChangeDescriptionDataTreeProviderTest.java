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
package org.eclipse.syson.tree.impactanalysis.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.change.ChangeDescription;
import org.eclipse.emf.ecore.change.util.ChangeRecorder;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.sirius.components.collaborative.dto.ImpactAnalysisReport;
import org.eclipse.sirius.components.core.api.IContentService;
import org.eclipse.sirius.components.core.api.IDefaultObjectSearchService;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.ILabelService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.core.api.labels.StyledString;
import org.eclipse.sirius.components.core.services.ComposedContentService;
import org.eclipse.sirius.components.datatree.DataTree;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.IStatus;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.components.representations.Success;
import org.eclipse.sirius.web.application.editingcontext.EditingContext;
import org.eclipse.sirius.web.application.impactanalysis.services.TreeImpactAnalysisReportProvider;
import org.eclipse.sirius.web.application.object.services.DefaultContentService;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerServices;
import org.eclipse.sirius.web.domain.services.api.IMessageService;
import org.eclipse.syson.application.services.SysONResourceService;
import org.eclipse.syson.services.DeleteService;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReferenceUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.tree.explorer.services.ComposedSysONExplorerService;
import org.eclipse.syson.tree.explorer.services.IRepresentationMetadataSearchServiceNoOp;
import org.eclipse.syson.tree.explorer.services.LibrarySearchServiceNoOp;
import org.eclipse.syson.tree.explorer.services.SysONDefaultExplorerServices;
import org.eclipse.syson.tree.explorer.services.SysONExplorerFilterService;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests the explorer labels used in impact analysis trees.
 *
 * @author Jerome Gout
 */
public class SysONChangeDescriptionDataTreeProviderTest {

    private final IIdentityService identityService = new TestIdentityService();

    private final IContentService contentService = new ComposedContentService(List.of(), new DefaultContentService(List.of()));

    private final ILabelService labelService = new TestLabelService();

    /**
     * Uses a part containing another part, with optional names and short names. Removing the child and then the
     * containing part must retain the explorer's labels in object changes, changed values and resource changes.
     */
    @ParameterizedTest
    @MethodSource("labels")
    @DisplayName("GIVEN parts with optional names, WHEN deletions are analyzed, THEN labels match the explorer without a generic type fallback")
    public void usesExplorerLabels(String name, String shortName, String expectedLabel) {
        // GIVEN a part containing another part, using the parameterized names and short names
        // Equivalent textual SysML with illustrative names: part parent { part child; }
        // Both illustrative names are replaced by the parameterized values, including the unnamed case.
        PartUsage parent = SysmlFactory.eINSTANCE.createPartUsage();
        parent.setDeclaredName(name);
        parent.setDeclaredShortName(shortName);
        PartUsage child = SysmlFactory.eINSTANCE.createPartUsage();
        child.setDeclaredName(name);
        child.setDeclaredShortName(shortName);
        OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
        membership.getOwnedRelatedElement().add(child);
        parent.getOwnedRelationship().add(membership);
        Resource resource = new ResourceImpl(URI.createURI("model.sysml"));
        resource.getContents().add(parent);
        AdapterFactoryEditingDomain domain = new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack());
        domain.getResourceSet().getResources().add(resource);
        IEMFEditingContext editingContext = new EditingContext("impact-labels", domain, Map.of(), List.of());
        SysONChangeDescriptionDataTreeProvider provider = this.getSysONChangeDescriptionDataTreeProvider();
        String parentId = this.identityService.getId(parent);
        ChangeRecorder recorder = new ChangeRecorder();

        // WHEN the child is removed through its owning membership
        recorder.beginRecording(List.of(resource));
        EcoreUtil.remove(membership);
        ChangeDescription change = recorder.endRecording();
        DataTree objectChanges = provider.getDataTree(editingContext, change).orElseThrow();

        // THEN the parent and deleted child use the explorer label, including empty labels and short names
        assertThat(objectChanges.nodes()).anySatisfy(node -> {
            assertThat(node.id()).isEqualTo(parentId);
            assertThat(node.label().toString()).isEqualTo(expectedLabel);
        });
        assertThat(objectChanges.nodes()).anySatisfy(node -> assertThat(node.label().toString()).isEqualTo("ownedRelationship: " + expectedLabel));

        // WHEN the original fixture is restored and the containing part is removed from the resource
        change.applyAndReverse();
        recorder.beginRecording(List.of(resource));
        EcoreUtil.remove(parent);
        ChangeDescription resourceChange = recorder.endRecording();
        DataTree resourceChanges = provider.getDataTree(editingContext, resourceChange).orElseThrow();

        // THEN the removed resource contents use the same explorer label
        assertThat(resourceChanges.nodes()).anySatisfy(node -> {
            assertThat(node.id()).isEqualTo(parentId + "#ADD");
            assertThat(node.label().toString()).isEqualTo(expectedLabel);
        });
        recorder.dispose();
    }

    /**
     * Uses a part with an optional name and short name. Renaming it and creating another part during simulation must
     * retain the original label, even empty, while the new part uses its current label.
     */
    @ParameterizedTest
    @MethodSource("labels")
    @DisplayName("GIVEN a part with an optional label, WHEN renamed in a preview, THEN its captured label takes priority and new elements use their current label")
    public void prioritizesCapturedLabels(String name, String shortName, String expectedLabel) {
        // GIVEN a part using the parameterized name and short name, including the unnamed case
        PartUsage part = SysmlFactory.eINSTANCE.createPartUsage();
        part.setDeclaredName(name);
        part.setDeclaredShortName(shortName);
        Resource resource = new ResourceImpl(URI.createURI("renaming.sysml"));
        resource.getContents().add(part);
        AdapterFactoryEditingDomain domain = new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack());
        domain.getResourceSet().getResources().add(resource);
        IEMFEditingContext editingContext = new EditingContext("renaming-impact", domain, Map.of(), List.of());
        DeleteWithImpactAnalysisExecutorService executorService = new DeleteWithImpactAnalysisExecutorService(this.getImpactAnalysisLabelService(), object -> false);
        ChangeRecorder recorder = new ChangeRecorder();

        // WHEN the preview renames the part and creates a nested part after the labels have been captured
        recorder.beginRecording(List.of(resource));
        IStatus status = executorService.executeWithLabelSnapshot(editingContext, () -> {
            // Equivalent textual SysML after the operation: part renamed { part created; }
            part.setDeclaredName("renamed");
            part.setDeclaredShortName(null);
            PartUsage created = SysmlFactory.eINSTANCE.createPartUsage();
            created.setDeclaredName("created");
            OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
            membership.getOwnedRelatedElement().add(created);
            part.getOwnedRelationship().add(membership);
            return new Success();
        });
        ChangeDescription change = recorder.endRecording();
        Success success = (Success) status;
        DeleteWithImpactAnalysisExecutorService.LabelSnapshot snapshot = (DeleteWithImpactAnalysisExecutorService.LabelSnapshot) success.getParameters()
                .get(DeleteWithImpactAnalysisExecutorService.LABEL_SNAPSHOT_PARAMETER);
        DataTree tree = this.getSysONChangeDescriptionDataTreeProvider().getDataTree(editingContext, change, snapshot.labels()).orElseThrow();

        // THEN the captured label wins over the current name, including an empty original label
        assertThat(snapshot.labels()).containsEntry(part, expectedLabel);
        assertThat(tree.nodes()).anySatisfy(node -> {
            assertThat(node.id()).isEqualTo(this.identityService.getId(part));
            assertThat(node.label().toString()).isEqualTo(expectedLabel);
        });
        assertThat(tree.nodes()).anySatisfy(node -> assertThat(node.label().toString()).isEqualTo("ownedRelationship: created"));
        recorder.dispose();
    }

    /**
     * Uses an unnamed usage whose name is inherited from a redefined attribute. Simulating deletion of the attribute
     * removes the redefinition and its inferred name; the report must retain the original explorer label.
     */
    @Test
    @DisplayName("GIVEN a usage named by redefinition, WHEN its target deletion is previewed, THEN the report retains its original label")
    public void retainsLabelWhenRedefinitionIsDeleted() {
        // GIVEN an attribute and a local usage deriving its name from a redefinition
        // Equivalent textual SysML: attribute attrVar1; part variantPart { :>> attrVar1; }
        AttributeUsage original = SysmlFactory.eINSTANCE.createAttributeUsage();
        original.setDeclaredName("attrVar1");
        PartUsage variantPart = SysmlFactory.eINSTANCE.createPartUsage();
        variantPart.setDeclaredName("variantPart");
        ReferenceUsage redefiningUsage = SysmlFactory.eINSTANCE.createReferenceUsage();
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        membership.getOwnedRelatedElement().add(redefiningUsage);
        variantPart.getOwnedRelationship().add(membership);
        Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        redefiningUsage.getOwnedRelationship().add(redefinition);
        redefinition.setRedefinedFeature(original);
        redefinition.setRedefiningFeature(redefiningUsage);
        Resource resource = new ResourceImpl(URI.createURI("redefinition.sysml"));
        resource.getContents().add(original);
        resource.getContents().add(variantPart);
        AdapterFactoryEditingDomain domain = new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack());
        domain.getResourceSet().getResources().add(resource);
        domain.getResourceSet().eAdapters().add(new ECrossReferenceAdapter());
        IEMFEditingContext editingContext = new EditingContext("redefinition-impact", domain, Map.of(), List.of());
        DeleteWithImpactAnalysisExecutorService executorService = new DeleteWithImpactAnalysisExecutorService(this.getImpactAnalysisLabelService(), object -> false);
        SysONChangeDescriptionDataTreeProvider dataTreeProvider = this.getSysONChangeDescriptionDataTreeProvider();
        IMessageService messageService = new IMessageService.NoOp();
        TreeImpactAnalysisReportProvider defaultReportProvider = new TreeImpactAnalysisReportProvider(dataTreeProvider::getDataTree, messageService);
        SysONTreeImpactAnalysisReportProvider reportProvider = new SysONTreeImpactAnalysisReportProvider(defaultReportProvider, dataTreeProvider, messageService);
        List<Message> messages = List.of(new Message("Deletion preview", MessageLevel.INFO));
        String additionalReport = "Additional impact information";
        assertThat(redefiningUsage.getDeclaredName()).isNull();
        assertThat(redefiningUsage.getName()).isEqualTo("attrVar1");
        ChangeRecorder recorder = new ChangeRecorder();

        // WHEN the real deletion service runs inside a preview carrying the original labels
        recorder.beginRecording(List.of(resource));
        IStatus status = executorService.executeWithLabelSnapshot(editingContext, () -> {
            new DeleteService().deleteFromModel(original);
            return new Success("semanticChange", Map.of(TreeImpactAnalysisReportProvider.IMPACT_ANALYSIS_MESSAGE_PARAMETER, List.of(additionalReport)), messages);
        });
        ChangeDescription change = recorder.endRecording();
        ImpactAnalysisReport report = reportProvider.getReport(editingContext, change, status).orElseThrow();

        // THEN the usage remains under variantPart without a name, but its report entry keeps the original label
        assertThat(redefiningUsage.getOwner()).isSameAs(variantPart);
        assertThat(redefiningUsage.getName()).isNull();
        assertThat(redefinition.eResource()).isNull();
        assertThat(report.impactTree().nodes()).anySatisfy(node -> {
            assertThat(node.id()).isEqualTo(this.identityService.getId(redefiningUsage));
            assertThat(node.parentId()).isEqualTo(this.identityService.getId(variantPart));
            assertThat(node.label().toString()).isEqualTo("attrVar1");
        });
        assertThat(report.additionalReports()).containsExactly(additionalReport);
        assertThat(status).isInstanceOfSatisfying(Success.class, success -> {
            assertThat(success.getChangeKind()).isEqualTo("semanticChange");
            assertThat(success.getMessages()).containsExactlyElementsOf(messages);
        });

        // WHEN another report is built without the preview's label snapshot
        ImpactAnalysisReport reportWithoutSnapshot = reportProvider.getReport(editingContext, change, new Success()).orElseThrow();

        // THEN labels are scoped to the original preview and do not leak into another report
        assertThat(reportWithoutSnapshot.impactTree().nodes()).anySatisfy(node -> {
            assertThat(node.id()).isEqualTo(this.identityService.getId(redefiningUsage));
            assertThat(node.label().toString()).isEmpty();
        });

        // WHEN the preview changes are reverted, as Sirius Web does before displaying the dialog
        change.applyAndReverse();

        // THEN the attribute and redefinition are restored and the original name is available again
        assertThat(original.eResource()).isSameAs(resource);
        assertThat(redefinition.getRedefinedFeature()).isSameAs(original);
        assertThat(redefiningUsage.getName()).isEqualTo("attrVar1");
        recorder.dispose();
    }

    private @NonNull SysONChangeDescriptionDataTreeProvider getSysONChangeDescriptionDataTreeProvider() {
        SysONExplorerFilterService filterService = new SysONExplorerFilterService(new SysONResourceService(new LibrarySearchServiceNoOp()));
        return new SysONChangeDescriptionDataTreeProvider(this.identityService, this.labelService,
                this.contentService, filterService, this.getImpactAnalysisLabelService());
    }

    private ImpactAnalysisTreeLabelService getImpactAnalysisLabelService() {
        SysONExplorerFilterService filterService = new SysONExplorerFilterService(new SysONResourceService(new LibrarySearchServiceNoOp()));
        IReadOnlyObjectPredicate readOnlyObjectPredicate = object -> false;
        ExplorerServices explorerServices = new ExplorerServices(this.identityService, new IObjectSearchService.NoOp(), this.contentService,
                new IRepresentationMetadataSearchServiceNoOp(), readOnlyObjectPredicate, new IDefaultObjectSearchService.NoOp());
        SysONDefaultExplorerServices defaultExplorerService = new SysONDefaultExplorerServices(this.identityService, this.contentService,
                explorerServices, this.labelService, filterService, readOnlyObjectPredicate);
        ComposedSysONExplorerService explorerService = new ComposedSysONExplorerService(List.of(), defaultExplorerService);
        return new ImpactAnalysisTreeLabelService(explorerService);
    }

    private static Stream<Arguments> labels() {
        return Stream.of(
                Arguments.of(null, null, ""),
                Arguments.of("", null, ""),
                Arguments.of(null, "id", "<id> "),
                Arguments.of("part", null, "part"),
                Arguments.of("part", "id", "<id> part"));
    }

    /**
     * Provides stable identifiers even after an element is detached from its resource.
     *
     * @author Jerome Gout
     */
    private static final class TestIdentityService extends IIdentityService.NoOp {

        @Override
        public String getId(Object object) {
            return Integer.toString(System.identityHashCode(object));
        }
    }

    /**
     * Reproduces the generic type fallback so the test detects its accidental use for unnamed parts.
     *
     * @author Jerome Gout
     */
    private static final class TestLabelService extends ILabelService.NoOp {

        @Override
        public StyledString getStyledLabel(Object object) {
            StyledString label = StyledString.of("model");
            if (object instanceof Element element && element.getName() != null) {
                label = StyledString.of(element.getName());
            } else if (object instanceof EObject eObject) {
                label = StyledString.of(eObject.eClass().getName());
            }
            return label;
        }
    }
}
