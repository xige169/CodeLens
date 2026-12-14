-- Legacy manual upgrade for versions predating the startup migration. Run on the selected CodeLens
-- database during maintenance; new installations already have this index.
SET @queue_ddl = IF(
    EXISTS (SELECT 1 FROM information_schema.statistics
            WHERE table_schema=DATABASE() AND table_name='evaluation'
              AND index_name='idx_evaluation_queue'),
    'SELECT 1',
    'ALTER TABLE evaluation ADD INDEX idx_evaluation_queue (status,id)'
);
PREPARE queue_upgrade FROM @queue_ddl;
EXECUTE queue_upgrade;
DEALLOCATE PREPARE queue_upgrade;
