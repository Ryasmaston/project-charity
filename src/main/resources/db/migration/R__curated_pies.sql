-- The curated pies on the Pies page (docs: V18__curated_pies.sql). A repeatable migration: Flyway runs it again
-- whenever this file changes, on every database, so to change the list, edit the two lists below and restart.
--
-- * key: fixed for each pie. Keep it when editing a pie, so the pie keeps its id, share link and copy count.
--   Removing a pie from the list deletes it; pies people copied from it are kept.
-- * category: a CharityCategory name, the cause the pie is for. Or, for a pie no cause fits (e.g. children),
--   leave it NULL and set beneficiary: a CharityBeneficiary name, who the pie helps. Pies for a user's chosen
--   causes, or the people they chose to help, are listed first.
-- * Each pie's percentages must add up to 100 (pies that don't aren't shown).
-- * Charities are matched by charity number. Any that aren't in the database yet (a new database, before the
--   register import has run) are added with the name given here; the import then fills in their details.
-- * Pies are listed in the order they're first added; new pies go at the end.

CREATE TEMPORARY TABLE curated_pie_list (sort INT, key TEXT, name TEXT, category TEXT, beneficiary TEXT, description TEXT) ON COMMIT DROP;
INSERT INTO curated_pie_list VALUES
    (1,  'animals',       'Furry Friends',        'ANIMALS',      NULL,       'Rescue, rehoming and care for animals across the UK.'),
    (2,  'environment',   'Planet First',         'ENVIRONMENT',  NULL,       'Protecting wildlife, woodland and oceans.'),
    (3,  'health',        'Beating Disease',      'HEALTH',       NULL,       'Research and care for cancer and heart disease.'),
    (4,  'mental-health', 'Mind Matters',         'HEALTH',       NULL,       'Support for mental health, from crisis lines to young people.'),
    (5,  'poverty',       'No One Goes Without',  'POVERTY',      NULL,       'Food, money advice and grants for people struggling to get by.'),
    (6,  'housing',       'A Home for Everyone',  'HOUSING',      NULL,       'Ending homelessness and helping people keep a home.'),
    (7,  'overseas-aid',  'Global Relief',        'OVERSEAS_AID', NULL,       'Emergency aid, clean water and medical care worldwide.'),
    (8,  'education',     'Learn & Grow',         'EDUCATION',    NULL,       'Helping children and young people learn and get started in life.'),
    (9,  'human-rights',  'Rights & Refuge',      'HUMAN_RIGHTS', NULL,       'Standing up for human rights and safety from abuse.'),
    (10, 'forces',        'For Those Who Served', 'ARMED_FORCES', NULL,       'Support for veterans and their families.'),
    (11, 'disability',    'Access for All',       'DISABILITY',   NULL,       'Equality and support for disabled people.'),
    (12, 'arts',          'Culture Keepers',      'ARTS',         NULL,       'Heritage, art and music for everyone.'),
    (13, 'children',      'Every Child Safe',     NULL,           'CHILDREN', 'Keeping children safe and giving them a fair start.'),
    (14, 'later-life',    'Golden Years',         NULL,           'ELDERLY',  'Care, company and support for older people and their families.');

CREATE TEMPORARY TABLE curated_slice_list (key TEXT, charity_number BIGINT, charity_name TEXT, percentage INT) ON COMMIT DROP;
INSERT INTO curated_slice_list VALUES
    ('animals',       219099,  'ROYAL SOCIETY FOR THE PREVENTION OF CRUELTY TO ANIMALS', 40),
    ('animals',       1167663, 'DOGS TRUST', 30),
    ('animals',       203644,  'CATS PROTECTION', 30),
    ('environment',   1081247, 'WWF - UK', 35),
    ('environment',   294344,  'THE WOODLAND TRUST', 25),
    ('environment',   1053988, 'CLIENTEARTH', 20),
    ('environment',   1004005, 'MARINE CONSERVATION SOCIETY', 20),
    ('health',        1089464, 'CANCER RESEARCH UK', 40),
    ('health',        225971,  'BRITISH HEART FOUNDATION', 30),
    ('health',        261017,  'MACMILLAN CANCER SUPPORT', 30),
    ('mental-health', 219830,  'MIND (THE NATIONAL ASSOCIATION FOR MENTAL HEALTH)', 40),
    ('mental-health', 219432,  'SAMARITANS', 30),
    ('mental-health', 1016968, 'YOUNG MINDS TRUST', 30),
    ('poverty',       1110522, 'THE TRUSSELL TRUST', 40),
    ('poverty',       207812,  'TURN2US', 30),
    ('poverty',       202918,  'OXFAM', 30),
    ('housing',       263710,  'SHELTER, NATIONAL CAMPAIGN FOR HOMELESS PEOPLE LIMITED', 35),
    ('housing',       1082947, 'CRISIS UK', 25),
    ('housing',       1149085, 'ST MUNGO COMMUNITY HOUSING ASSOCIATION', 20),
    ('housing',       292411,  'CENTREPOINT SOHO', 20),
    ('overseas-aid',  220949,  'THE BRITISH RED CROSS SOCIETY', 25),
    ('overseas-aid',  1026588, 'MEDECINS SANS FRONTIERES (UK)', 25),
    ('overseas-aid',  288701,  'WATERAID', 25),
    ('overseas-aid',  1072612, 'THE UNITED KINGDOM COMMITTEE FOR UNICEF', 25),
    ('education',     1098294, 'TEACH FIRST', 35),
    ('education',     1079675, 'THE KING''S TRUST', 35),
    ('education',     313343,  'BOOKTRUST', 30),
    ('human-rights',  1051681, 'AMNESTY INTERNATIONAL UK SECTION CHARITABLE TRUST', 30),
    ('human-rights',  1000340, 'FREEDOM FROM TORTURE', 25),
    ('human-rights',  277424,  'REFUGE', 25),
    ('human-rights',  1101255, 'STONEWALL EQUALITY LIMITED', 20),
    ('forces',        219279,  'THE ROYAL BRITISH LEGION', 35),
    ('forces',        1120920, 'HELP FOR HEROES', 25),
    ('forces',        206002,  'COMBAT STRESS', 20),
    ('forces',        216227,  'BLIND VETERANS UK', 20),
    ('disability',    208231,  'SCOPE', 30),
    ('disability',    222377,  'ROYAL MENCAP SOCIETY', 25),
    ('disability',    226227,  'THE ROYAL NATIONAL INSTITUTE OF BLIND PEOPLE', 25),
    ('disability',    269425,  'THE NATIONAL AUTISTIC SOCIETY', 20),
    ('arts',          205846,  'THE NATIONAL TRUST FOR PLACES OF HISTORIC INTEREST OR NATURAL BEAUTY', 40),
    ('arts',          209174,  'NATIONAL ART COLLECTIONS FUND', 35),
    ('arts',          519243,  'YOUTH MUSIC', 25),
    ('children',      216401,  'THE NATIONAL SOCIETY FOR THE PREVENTION OF CRUELTY TO CHILDREN', 35),
    ('children',      213890,  'THE SAVE THE CHILDREN FUND', 35),
    ('children',      216250,  'BARNARDO''S', 30),
    ('later-life',    1128267, 'AGE UK', 40),
    ('later-life',    296645,  'ALZHEIMER''S SOCIETY', 30),
    ('later-life',    207994,  'MARIE CURIE', 30);

-- 1. Every charity the pies use exists (the register import updates these by charity number later)
INSERT INTO charities (charity_number, name)
SELECT DISTINCT charity_number, charity_name FROM curated_slice_list
ON CONFLICT (charity_number) DO NOTHING;

-- 2. Pies no longer in the list go (copies of them keep their slices and lose the link)
DELETE FROM pies WHERE curated_key IS NOT NULL AND curated_key NOT IN (SELECT key FROM curated_pie_list);

-- 3. The pies: added in list order, or updated in place by key
INSERT INTO pies (curated_key, name, category, beneficiary, description, visibility, shared_at, created_at)
SELECT key, name, category, beneficiary, description, 'PUBLIC', now(), now() FROM curated_pie_list ORDER BY sort
ON CONFLICT (curated_key) DO UPDATE
    SET name = EXCLUDED.name, category = EXCLUDED.category, beneficiary = EXCLUDED.beneficiary,
        description = EXCLUDED.description, visibility = 'PUBLIC';

-- 4. Their slices, replaced
DELETE FROM pie_slices WHERE pie_id IN (SELECT id FROM pies WHERE curated_key IS NOT NULL);
INSERT INTO pie_slices (pie_id, charity_id, percentage)
SELECT p.id, c.id, s.percentage
FROM curated_slice_list s
JOIN pies p ON p.curated_key = s.key
JOIN charities c ON c.charity_number = s.charity_number;
