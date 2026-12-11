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

import PublishIcon from '@mui/icons-material/Publish';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import { Theme } from '@mui/material/styles';
import TextField from '@mui/material/TextField';
import { useState } from 'react';
import { makeStyles } from 'tss-react/mui';
import { InsertTextualSysMLv2ModalProps } from './InsertTextualSysMLv2Modal.types';
import { NewObjectAsTextReport } from './NewObjectAsTextDocumentReport';
import { useInsertTextualSysMLv2 } from './useInsertTextualSysMLv2';

const useInsertTextualSysMLv2ModalStyles = makeStyles()((theme: Theme) => ({
  form: {
    display: 'flex',
    flexDirection: 'row',
    '& > *': {
      marginBottom: theme.spacing(1),
    },
  },
  textarea: {
    flexGrow: 1,
  },
  actions: {
    marginRight: theme.spacing(2),
    marginBottom: theme.spacing(1),
  },
}));

export const InsertTextualSysMLv2Modal = ({ editingContextId, item, onClose }: InsertTextualSysMLv2ModalProps) => {
  const { classes } = useInsertTextualSysMLv2ModalStyles();

  const [textualContent, setTextualContent] = useState<string>('');

  const { insertTextualSysMLv2, loading, textualSysMLv2Inserted, hasResult, messages } = useInsertTextualSysMLv2();

  const onInsertTextualSysMLv2 = (event: React.MouseEvent<HTMLButtonElement, MouseEvent>) => {
    event.preventDefault();
    insertTextualSysMLv2(editingContextId, item.id, textualContent);
  };

  return (
    <>
      <Dialog
        open={true}
        onClose={onClose}
        aria-labelledby="dialog-title"
        maxWidth="md"
        fullWidth
        data-testid={'insert-textual-sysmlv2-modal'}
        onKeyDown={(e) => e.stopPropagation()}>
        <DialogTitle id="dialog-title">Enter or paste SysMLv2 text to create new objects in the model</DialogTitle>
        <DialogContent>
          <div className={classes.form}>
            <TextField
              id="insert-textual-sysmlv2-modal-textarea"
              data-testid="insert-textual-sysmlv2-modal-textarea"
              disabled={loading || textualSysMLv2Inserted}
              className={classes.textarea}
              autoFocus
              multiline
              minRows={35}
              maxRows={35}
              variant="outlined"
              onChange={(event) => setTextualContent(event.target.value)}
            />
          </div>
          {!loading && hasResult ? (
            <NewObjectAsTextReport messages={messages} success={textualSysMLv2Inserted} />
          ) : null}
        </DialogContent>
        <DialogActions className={classes.actions}>
          <Button
            variant="contained"
            disabled={loading || textualContent.length === 0 || textualSysMLv2Inserted}
            data-testid="insert-textual-sysmlv2-submit"
            color="primary"
            onClick={(event) => onInsertTextualSysMLv2(event)}
            startIcon={
              loading ? <CircularProgress size="20px" data-testid="create-objects-circular-loading" /> : <PublishIcon />
            }>
            Create Objects
          </Button>
          <Button
            variant={'contained'}
            color="primary"
            type="button"
            form="upload-form-id"
            data-testid="new-object-from-text-close"
            onClick={() => onClose()}>
            Close
          </Button>
        </DialogActions>
      </Dialog>
    </>
  );
};
