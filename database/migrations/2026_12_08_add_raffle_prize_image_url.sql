BEGIN;

ALTER TABLE turifa.raffles
	ADD COLUMN IF NOT EXISTS prize_image_url varchar(2048);

COMMIT;
