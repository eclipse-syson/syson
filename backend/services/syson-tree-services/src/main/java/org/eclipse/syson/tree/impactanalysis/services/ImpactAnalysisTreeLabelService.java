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

import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.tree.explorer.services.api.ISysONExplorerService;
import org.springframework.stereotype.Service;

/**
 * Provides impact analysis tree labels aligned with explorer's ones.
 *
 * @author Jerome Gout
 */
@Service
public class ImpactAnalysisTreeLabelService {

    private final ISysONExplorerService explorerService;

    /**
     * Creates a label service for impact analysis trees.
     *
     * @param explorerService
     *            the service that supplies the short name, label and type displayed in the Explorer
     */
    public ImpactAnalysisTreeLabelService(ISysONExplorerService explorerService) {
        this.explorerService = Objects.requireNonNull(explorerService);
    }

    /**
     * Builds a plain-text label from the element's Explorer short name, label and type.
     *
     * @param element
     *            the SysML element to label
     * @return the element's Explorer label for the impact analysis tree
     */
    public String getLabel(Element element) {
        return this.explorerService.getShortName(element) + this.explorerService.getLabel(element) + this.explorerService.getType(element);
    }
}
