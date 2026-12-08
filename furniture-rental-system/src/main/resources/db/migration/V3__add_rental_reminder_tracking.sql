ALTER TABLE rental
ADD COLUMN reminder_due_date DATE NULL,
ADD COLUMN reminder_stage VARCHAR(255) NULL;