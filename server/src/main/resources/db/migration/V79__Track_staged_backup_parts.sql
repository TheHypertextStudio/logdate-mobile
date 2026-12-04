-- Parts of a backup sent in parts are tracked from their first write until the backup completes,
-- is abandoned or expires, so identity changes and recovery see them.
ALTER TABLE object_upload_intents
DROP CONSTRAINT object_upload_intents_upload_kind_check;

ALTER TABLE object_upload_intents
ADD CONSTRAINT object_upload_intents_upload_kind_check CHECK (
  upload_kind IN (
    'HOSTED_REPO',
    'MEDIA',
    'BACKUP',
    'SPACE',
    'BACKUP_PART'
  )
);
