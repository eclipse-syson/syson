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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IIdentityService;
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
import org.eclipse.syson.sysml.Element;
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

    private final SysONObjectRestService objectRestService;

    private final IProjectSemanticDataSearchService projectSemanticDataSearchService;

    private final SysMLv2SerializerConfig sysMLv2SerializerConfig;

    public SysONProjectDataVersioningRestService(IDefaultProjectDataVersioningRestService defaultProjectDataVersioningRestService, IIdentityService identityService,
            SysONObjectRestService objectRestService, IProjectSemanticDataSearchService projectSemanticDataSearchService, SysMLv2SerializerConfig sysMLv2SerializerConfig) {
        this.defaultProjectDataVersioningRestService = Objects.requireNonNull(defaultProjectDataVersioningRestService);
        this.identityService = Objects.requireNonNull(identityService);
        this.objectRestService = Objects.requireNonNull(objectRestService);
        this.projectSemanticDataSearchService = Objects.requireNonNull(projectSemanticDataSearchService);
        this.sysMLv2SerializerConfig = Objects.requireNonNull(sysMLv2SerializerConfig);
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
        return this.defaultProjectDataVersioningRestService.createCommit(editingContext, branchId, changes);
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
                var dataVersion = new RestDataVersion(changeId, new RestDataIdentity(this.getDataIdentityId(element, elementId)), elementAsMap);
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
                        dataVersion = new RestDataVersion(changeId, new RestDataIdentity(this.getDataIdentityId(element, elementId)), elementAsMap);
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
     * The specification requires the id of a DataIdentity to be the id of its Data, which is the elementId for a SysML
     * element. It may be different from the id used internally by Sirius Web to identify the object.
     */
    private UUID getDataIdentityId(Object object, String defaultId) {
        return Optional.of(object)
                .filter(Element.class::isInstance)
                .map(Element.class::cast)
                .map(Element::getElementId)
                .flatMap(new UUIDParser()::parse)
                .orElseGet(() -> UUID.fromString(defaultId));
    }

    protected Optional<String> getProjectId(String editingContextId) {
        return new UUIDParser().parse(editingContextId)
                .flatMap(semanticDataId -> this.projectSemanticDataSearchService.findBySemanticDataId(AggregateReference.to(semanticDataId)))
                .map(ProjectSemanticData::getProject)
                .map(AggregateReference::getId);
    }
}
