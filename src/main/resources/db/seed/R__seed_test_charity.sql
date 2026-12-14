-- Dev-only seed data (this folder is only on Flyway's path in application-dev.properties).
-- A charity with no Auth0 login, just there to receive test donations.
-- Names aren't unique since V11, so check for it instead of using ON CONFLICT.
INSERT INTO charities (name, points)
SELECT 'Test Charity', 0
WHERE NOT EXISTS (SELECT 1 FROM charities WHERE name = 'Test Charity');