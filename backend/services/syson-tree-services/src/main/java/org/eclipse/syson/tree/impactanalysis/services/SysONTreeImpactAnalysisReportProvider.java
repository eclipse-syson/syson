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

import java.util.Objects;
import java.util.Optional;

import org.eclipse.emf.ecore.change.ChangeDescription;
import org.eclipse.sirius.components.collaborative.dto.ImpactAnalysisReport;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.representations.IStatus;
import org.eclipse.sirius.components.representations.Success;
import org.eclipse.sirius.web.application.impactanalysis.services.TreeImpactAnalysisReportProvider;
import org.eclipse.sirius.web.application.impactanalysis.services.api.ITreeImpactAnalysisReportProvider;
import org.eclipse.sirius.web.domain.services.api.IMessageService;
import org.eclipse.syson.tree.impactanalysis.services.DeleteWithImpactAnalysisExecutorService.LabelSnapshot;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * Supplies pre-simulation labels to SysON trees while retaining Sirius Web's report construction.
 *
 * @author Jerome Gout
 */
@Service
@Primary
public class SysONTreeImpactAnalysisReportProvider implements ITreeImpactAnalysisReportProvider {

    private final TreeImpactAnalysisReportProvider defaultReportProvider;

    private final SysONChangeDescriptionDataTreeProvider dataTreeProvider;

    private final IMessageService messageService;

    public SysONTreeImpactAnalysisReportProvider(TreeImpactAnalysisReportProvider defaultReportProvider, SysONChangeDescriptionDataTreeProvider dataTreeProvider, IMessageService messageService) {
        this.defaultReportProvider = Objects.requireNonNull(defaultReportProvider);
        this.dataTreeProvider = Objects.requireNonNull(dataTreeProvider);
        this.messageService = Objects.requireNonNull(messageService);
    }

    @Override
    public Optional<ImpactAnalysisReport> getReport(IEditingContext editingContext, ChangeDescription changeDescription, IStatus toolExecutionStatus) {
        ITreeImpactAnalysisReportProvider reportProvider = this.defaultReportProvider;
        if (toolExecutionStatus instanceof Success success
                && success.getParameters().get(DeleteWithImpactAnalysisExecutorService.LABEL_SNAPSHOT_PARAMETER) instanceof LabelSnapshot(java.util.Map<org.eclipse.syson.sysml.Element, String> labels)) {
            reportProvider = new TreeImpactAnalysisReportProvider(
                    (context, changes) -> this.dataTreeProvider.getDataTree(context, changes, labels), this.messageService);
        }
        return reportProvider.getReport(editingContext, changeDescription, toolExecutionStatus);
    }
}
