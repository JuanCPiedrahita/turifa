BEGIN;

ALTER TABLE turifa.roles
	DROP CONSTRAINT IF EXISTS ck_roles_code;

ALTER TABLE turifa.roles
	ADD CONSTRAINT ck_roles_code
	CHECK (role_code IN ('ADMIN', 'SELLER', 'CLIENT'));

COMMIT;
