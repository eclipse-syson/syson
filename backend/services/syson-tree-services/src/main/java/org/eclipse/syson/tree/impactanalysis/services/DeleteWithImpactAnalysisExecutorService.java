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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import org.eclipse.emf.common.util.TreeIterator;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.IStatus;
import org.eclipse.sirius.components.representations.Success;
import org.eclipse.syson.sysml.Element;
import org.springframework.stereotype.Service;

/**
 * Executes deletion previews with a preliminary capture of elements label.
 *
 * @author Jerome Gout
 */
@Service
public class DeleteWithImpactAnalysisExecutorService {

    public static final String LABEL_SNAPSHOT_PARAMETER = "sysonImpactAnalysisLabelSnapshot";

    private final ImpactAnalysisTreeLabelService impactAnalysisTreeLabelService;

    private final IReadOnlyObjectPredicate readOnlyObjectPredicate;

    public DeleteWithImpactAnalysisExecutorService(ImpactAnalysisTreeLabelService impactAnalysisTreeLabelService, IReadOnlyObjectPredicate readOnlyObjectPredicate) {
        this.impactAnalysisTreeLabelService = Objects.requireNonNull(impactAnalysisTreeLabelService);
        this.readOnlyObjectPredicate = Objects.requireNonNull(readOnlyObjectPredicate);
    }

    /**
     * Runs a simulation and carries its original labels in the successful result for the report provider.
     * Call this only for previews, not for confirmed operations.
     */
    public IStatus executeWithLabelSnapshot(IEditingContext editingContext, Supplier<IStatus> operation) {
        LabelSnapshot snapshot = this.captureLabels(editingContext);
        IStatus result = operation.get();
        if (result instanceof Success success) {
            Map<String, Object> parameters = new HashMap<>(success.getParameters());
            parameters.put(LABEL_SNAPSHOT_PARAMETER, snapshot);
            result = new Success(success.getChangeKind(), parameters, success.getMessages());
        }
        return result;
    }

    private LabelSnapshot captureLabels(IEditingContext editingContext) {
        Map<Element, String> labels = new HashMap<>();
        if (editingContext instanceof IEMFEditingContext emfEditingContext) {
            // Only traverse loaded, editable resources. Affected elements may belong to another model resource.
            for (Resource resource : List.copyOf(emfEditingContext.getDomain().getResourceSet().getResources())) {
                if (!this.readOnlyObjectPredicate.test(resource)) {
                    TreeIterator<EObject> contents = EcoreUtil.getAllProperContents(resource, false);
                    while (contents.hasNext()) {
                        EObject object = contents.next();
                        if (object instanceof Element element) {
                            String label = this.impactAnalysisTreeLabelService.getLabel(element);
                            labels.put(element, label);
                        }
                    }
                }
            }
        }
        return new LabelSnapshot(labels);
    }

    /**
     * Immutable labels scoped to one simulation. EObject identity remains stable until its report is built.
     *
     * @author Jerome Gout
     */
    public record LabelSnapshot(Map<Element, String> labels) {

        public LabelSnapshot {
            labels = Map.copyOf(labels);
        }
    }
}
