-- Anonymous donations: the donation is recorded against the user as normal, but the charity doesn't see who gave it.
ALTER TABLE transactions ADD COLUMN anonymous BOOLEAN NOT NULL DEFAULT FALSE;
