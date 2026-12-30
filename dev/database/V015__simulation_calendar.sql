-- Persist the day the simulation starts; a later posting must not move the baseline.
ALTER TABLE erp_simulation ADD COLUMN start_on DATE NULL;
UPDATE erp_simulation SET start_on=DATE(created_at) WHERE start_on IS NULL;
ALTER TABLE erp_simulation MODIFY start_on DATE NOT NULL;
