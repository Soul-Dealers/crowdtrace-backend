-- Up to two more public numbers beside public_contact_number, in the order the reporter gave them.
ALTER TABLE cases
    ADD COLUMN additional_contact_numbers TEXT[] NOT NULL DEFAULT '{}',
    ADD CONSTRAINT ck_cases_additional_contact_numbers CHECK (cardinality(additional_contact_numbers) <= 2);
