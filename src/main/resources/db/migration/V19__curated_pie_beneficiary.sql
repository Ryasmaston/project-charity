-- Who a curated pie helps (a CharityBeneficiary name), for pies such as children's or later life that no cause
-- fits. Like category, users whose preferences include it see the pie first. Null for users' pies.
ALTER TABLE pies ADD COLUMN beneficiary VARCHAR(20);
