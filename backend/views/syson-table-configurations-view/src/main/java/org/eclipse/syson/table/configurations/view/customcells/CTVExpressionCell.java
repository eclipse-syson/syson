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
package org.eclipse.syson.table.configurations.view.customcells;

import java.util.UUID;

import org.eclipse.sirius.components.representations.IProps;
import org.eclipse.sirius.components.tables.ICell;

/**
 * Value cell displaying a contextual attribute's local expression and identifying the feature chain to edit.
 * The local-expression flag determines whether the frontend opens the editor in create or edit mode.
 *
 * @param id the cell identifier
 * @param descriptionId the cell description identifier
 * @param columnId the containing column identifier
 * @param targetObjectId the contextual feature chain identifier used by expression requests
 * @param value the formatted local value displayed in the cell
 * @param hasLocalExpression whether the target feature owns a local value expression
 *
 * @author Jerome Gout
 */
public record CTVExpressionCell(UUID id, String descriptionId, UUID columnId, String targetObjectId, String value, boolean hasLocalExpression) implements ICell, IProps {

    public static final String TYPE = "CTV_EXPRESSION";

    /**
     * {@inheritDoc}
     */
    @Override
    public UUID getId() {
        return this.id;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getDescriptionId() {
        return this.descriptionId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getType() {
        return TYPE;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public UUID getColumnId() {
        return this.columnId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getTargetObjectId() {
        return this.targetObjectId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getTargetObjectKind() {
        return "";
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getTooltipValue() {
        return "Edit Expression";
    }
}
