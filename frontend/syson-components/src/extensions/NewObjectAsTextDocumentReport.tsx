/*******************************************************************************
 * Copyright (c) 2025, 2026 Obeo.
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

import GetAppIcon from '@mui/icons-material/GetApp';
import Button from '@mui/material/Button';
import Typography from '@mui/material/Typography';
import { Theme } from '@mui/material/styles';
import { makeStyles } from 'tss-react/mui';
import { NewObjectAsTextReportProps } from './NewObjectAsTextDocumentReport.types';

const useNewObjectAsTextReportStyles = makeStyles()((theme: Theme) => ({
  report: {
    display: 'flex',
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing(2),
  },
  message: {
    color: theme.palette.text.secondary,
  },
}));

export const NewObjectAsTextReport = ({ messages, success }: NewObjectAsTextReportProps) => {
  const onDownloadReport = () => {
    const report = messages.map((message) => message.body).join('\n');
    const blob = new Blob([report], { type: 'text/plain;charset=utf-8' });
    const url = window.URL.createObjectURL(blob);
    const hyperlink = document.createElement('a');
    hyperlink.download = 'upload-document-report.txt';
    hyperlink.href = url;
    hyperlink.click();
    window.URL.revokeObjectURL(url);
  };

  const { classes } = useNewObjectAsTextReportStyles();

  let summary = 'No objects were created';
  if (success) {
    summary =
      messages.length === 0
        ? 'The new object has been successfully created'
        : `The new object has been partially created (${messages.length} limitations)`;
  }

  return (
    <div className={classes.report}>
      <Typography variant="body1" role="status">
        {summary}
      </Typography>
      {messages.length > 0 ? (
        <Button
          variant="outlined"
          size="small"
          color="primary"
          type="button"
          startIcon={<GetAppIcon />}
          data-testid="new-object-as-text-download-report"
          onClick={onDownloadReport}>
          Download report
        </Button>
      ) : null}
    </div>
  );
};
