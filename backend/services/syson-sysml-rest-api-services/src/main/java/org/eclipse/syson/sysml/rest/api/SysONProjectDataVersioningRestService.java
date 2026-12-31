/*******************************************************************************
 * Copyright (c) 2024, 2026 Obeo.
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
package org.eclipse.syson.sysml.rest.api;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.web.application.UUIDParser;
import org.eclipse.sirius.web.application.project.data.versioning.dto.ChangeType;
import org.eclipse.sirius.web.application.project.data.versioning.dto.RestBranch;
import org.eclipse.sirius.web.application.project.data.versioning.dto.RestCommit;
import org.eclipse.sirius.web.application.project.data.versioning.dto.RestDataIdentity;
import org.eclipse.sirius.web.application.project.data.versioning.dto.RestDataVersion;
import org.eclipse.sirius.web.application.project.data.versioning.services.api.IDefaultProjectDataVersioningRestService;
import org.eclipse.sirius.web.application.project.data.versioning.services.api.IProjectDataVersioningRestServiceDelegate;
import org.eclipse.sirius.web.projects.semanticdata.domain.ProjectSemanticData;
import org.eclipse.sirius.web.projects.semanticdata.domain.services.api.IProjectSemanticDataSearchService;
import org.eclipse.syson.services.UtilService;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.stereotype.Service;

import tools.jackson.core.type.TypeReference;

/**
 * SysON implementation of the Sirius Web delegate service used by project-data-versioning-related REST APIs.
 *
 * @author arichard
 */
@Service
public class SysONProjectDataVersioningRestService implements IProjectDataVersioningRestServiceDelegate {

    private final IDefaultProjectDataVersioningRestService defaultProjectDataVersioningRestService;

    private final IIdentityService identityService;

    private final IObjectSearchService objectSearchService;

    private final SysONObjectRestService objectRestService;

    private final IProjectSemanticDataSearchService projectSemanticDataSearchService;

    private final SysMLv2SerializerConfig sysMLv2SerializerConfig;

    private final UtilService utilService;

    public SysONProjectDataVersioningRestService(IDefaultProjectDataVersioningRestService defaultProjectDataVersioningRestService, IIdentityService identityService,
            IObjectSearchService objectSearchService, SysONObjectRestService objectRestService, IProjectSemanticDataSearchService projectSemanticDataSearchService, SysMLv2SerializerConfig sysMLv2SerializerConfig) {
        this.defaultProjectDataVersioningRestService = Objects.requireNonNull(defaultProjectDataVersioningRestService);
        this.identityService = Objects.requireNonNull(identityService);
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.objectRestService = Objects.requireNonNull(objectRestService);
        this.projectSemanticDataSearchService = Objects.requireNonNull(projectSemanticDataSearchService);
        this.sysMLv2SerializerConfig = Objects.requireNonNull(sysMLv2SerializerConfig);
        this.utilService = new UtilService();
    }

    @Override
    public boolean canHandle(IEditingContext editingContext) {
        return true;
    }

    @Override
    public List<RestCommit> getCommits(IEditingContext editingContext) {
        return this.defaultProjectDataVersioningRestService.getCommits(editingContext);
    }

    @Override
    public RestCommit createCommit(IEditingContext editingContext, Optional<UUID> branchId, List<RestDataVersion> changes) {
        var changesToApply = changes.stream()
                .map(change -> this.toCreationIfIdentityIsNew(editingContext, change))
                .toList();

        var previousRootObjects = new HashSet<>(this.getAllRootObjects(editingContext));
        var commit = this.defaultProjectDataVersioningRestService.createCommit(editingContext, branchId, changesToApply);
        this.getAllRootObjects(editingContext).stream()
                .filter(rootObject -> !previousRootObjects.contains(rootObject))
                .filter(Element.class::isInstance)
                .map(Element.class::cast)
                .filter(element -> !this.utilService.isRootNamespace(element))
                .forEach(this::moveInRootNamespace);
        return commit;
    }

    @Override
    public RestCommit getCommitById(IEditingContext editingContext, UUID commitId) {
        return this.defaultProjectDataVersioningRestService.getCommitById(editingContext, commitId);
    }

    @Override
    public List<RestDataVersion> getCommitChange(IEditingContext editingContext, UUID commitId, List<ChangeType> changeTypes) {
        List<RestDataVersion> dataVersions = new ArrayList<>();
        var projectId = this.getProjectId(editingContext.getId());
        var changeTypesAllowed = changeTypes == null || changeTypes.isEmpty();
        if (commitId != null && projectId.isPresent() && Objects.equals(commitId.toString(), projectId.get()) && changeTypesAllowed) {
            var elements = this.objectRestService.getElements(editingContext);
            for (var element : elements) {
                var elementId = this.identityService.getId(element);
                var changeId = UUID.nameUUIDFromBytes((commitId + elementId).getBytes());
                Map<String, Object> elementAsMap = this.sysMLv2SerializerConfig.getCustomObjectMapper().convertValue(element, new TypeReference<>() {
                });
                var dataVersion = new RestDataVersion(changeId, new RestDataIdentity(UUID.fromString(elementId)), elementAsMap);
                dataVersions.add(dataVersion);
            }
        }
        return dataVersions;
    }

    @Override
    public RestDataVersion getCommitChangeById(IEditingContext editingContext, UUID commitId, UUID changeId) {
        RestDataVersion dataVersion = null;
        var projectId = this.getProjectId(editingContext.getId());
        if (changeId != null && projectId.isPresent() && Objects.equals(commitId.toString(), projectId.get())) {
            var elements = this.objectRestService.getElements(editingContext);
            for (var element : elements) {
                var elementId = this.identityService.getId(element);
                if (elementId != null) {
                    var computedChangeId = UUID.nameUUIDFromBytes((commitId + elementId).getBytes());
                    if (Objects.equals(changeId.toString(), computedChangeId.toString())) {
                        Map<String, Object> elementAsMap = this.sysMLv2SerializerConfig.getCustomObjectMapper().convertValue(element, new TypeReference<>() {
                        });
                        dataVersion = new RestDataVersion(changeId, new RestDataIdentity(UUID.fromString(elementId)), elementAsMap);
                        break;
                    }
                }
            }
        }
        return dataVersion;
    }

    @Override
    public List<RestBranch> getBranches(IEditingContext editingContext) {
        return this.defaultProjectDataVersioningRestService.getBranches(editingContext);
    }

    @Override
    public RestBranch createBranch(IEditingContext editingContext, String branchName, UUID commitId) {
        return this.defaultProjectDataVersioningRestService.createBranch(editingContext, branchName, commitId);
    }

    @Override
    public RestBranch getBranchById(IEditingContext editingContext, UUID branchId) {
        return this.defaultProjectDataVersioningRestService.getBranchById(editingContext, branchId);
    }

    @Override
    public RestBranch deleteBranch(IEditingContext editingContext, UUID branchId) {
        return this.defaultProjectDataVersioningRestService.getBranchById(editingContext, branchId);
    }

    /**
     * A client can create an element by providing an identity which does not exist yet. The default implementation only
     * creates elements for changes without identity, so such a change is converted. The new element uses the id of the
     * identity, as required by the specification.
     */
    private RestDataVersion toCreationIfIdentityIsNew(IEditingContext editingContext, RestDataVersion change) {
        var result = change;
        var identity = change.identity();
        if (change.payload() != null && identity != null && this.objectSearchService.getObject(editingContext, identity.id().toString()).isEmpty()) {
            var payload = new LinkedHashMap<>(change.payload());
            payload.put("@id", identity.id().toString());
            payload.put(SysmlPackage.eINSTANCE.getElement_ElementId().getName(), identity.id().toString());
            result = new RestDataVersion(change.id(), null, payload);
        }
        return result;
    }

    private List<EObject> getAllRootObjects(IEditingContext editingContext) {
        return Optional.of(editingContext)
                .filter(IEMFEditingContext.class::isInstance)
                .map(IEMFEditingContext.class::cast)
                .stream()
                .flatMap(emfEditingContext -> emfEditingContext.getDomain().getResourceSet().getResources().stream())
                .flatMap(resource -> resource.getContents().stream())
                .toList();
    }

    /**
     * The default implementation adds the new elements without owner next to the root Namespace of the document. In SysML,
     * they have to be owned by this root Namespace.
     */
    private void moveInRootNamespace(Element element) {
        var resource = element.eResource();
        var rootNamespace = resource.getContents().stream()
                .filter(Namespace.class::isInstance)
                .map(Namespace.class::cast)
                .filter(this.utilService::isRootNamespace)
                .findFirst()
                .orElseGet(() -> {
                    var newRootNamespace = SysmlFactory.eINSTANCE.createNamespace();
                    resource.getContents().add(newRootNamespace);
                    return newRootNamespace;
                });
        if (element instanceof Relationship relationship) {
            rootNamespace.getOwnedRelationship().add(relationship);
        } else {
            var owningMembership = SysmlFactory.eINSTANCE.createOwningMembership();
            rootNamespace.getOwnedRelationship().add(owningMembership);
            owningMembership.getOwnedRelatedElement().add(element);
        }
    }

    protected Optional<String> getProjectId(String editingContextId) {
        return new UUIDParser().parse(editingContextId)
                .flatMap(semanticDataId -> this.projectSemanticDataSearchService.findBySemanticDataId(AggregateReference.to(semanticDataId)))
                .map(ProjectSemanticData::getProject)
                .map(AggregateReference::getId);
    }
}
