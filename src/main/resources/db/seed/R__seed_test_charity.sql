-- Dev-only seed data (this folder is only on Flyway's path in application-dev.properties).
-- A charity with no Auth0 login, just there to receive test donations.
INSERT INTO charities (name, points) VALUES ('Test Charity', 0)
ON CONFLICT (name) DO NOTHING;
