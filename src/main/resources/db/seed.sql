-- EventForge demonstration data. DatabaseManager.loadSeedDataIfEmpty runs this once, on the first start,
-- when the conventions table is empty. Edit or replace it with your own convention before real use.
-- Demo staff logins: organizer / Organizer#2026 and staff / Staff#2026. Change these before real use:
-- the hashes below are PBKDF2WithHmacSHA256 (600,000 iterations), the same format PasswordHasher writes.

INSERT INTO conventions (convention_id, name, start_date, end_date)
VALUES (1, 'ForgeCon 2026', '2026-10-09', '2026-10-11');

INSERT INTO users (username, password_hash, salt, role) VALUES
 ('organizer', '4470e991491aea4085b92c1bb2b217ad84fa19be890a44cacd09f436af96d873',
               'f4ffed46f63eebc898ff956b9576d829', 'ORGANIZER'),
 ('staff',     '0ec98c6e69a5c6d7b4ee87837aea6b86881ad4b290e5a21841b7391c0dd36090',
               'a66a2580ac4aad600a226eccc2699017', 'EVENT_STAFF');

INSERT INTO rooms (name, capacity) VALUES
 ('Main Hall', 200),
 ('Workshop Room 1', 30),
 ('Workshop Room 2', 30),
 ('Panel Room', 80);

INSERT INTO attendees (convention_id, first_name, last_name, email, phone, badge_type) VALUES
 (1, 'Alex',   'Rivera',  'alex.rivera@example.com',  '555-0101', 'GENERAL'),
 (1, 'Sam',    'Lee',     'sam.lee@example.com',      '555-0102', 'VIP'),
 (1, 'Pat',    'Kim',     'pat.kim@example.com',      '555-0103', 'GENERAL'),
 (1, 'Morgan', 'Chen',    'morgan.chen@example.com',  '555-0104', 'VENDOR'),
 (1, 'Jordan', 'Patel',   'jordan.patel@example.com', '555-0105', 'GENERAL'),
 (1, 'Casey',  'Nguyen',  'casey.nguyen@example.com', NULL,       'GUEST');

-- Scheduled events hold a room; unassigned events are waiting for UC-4.
INSERT INTO events (convention_id, name, description, event_date, start_time, end_time,
                    max_capacity, status, room_id) VALUES
 (1, 'Opening Ceremony',  'Welcome and schedule overview',  '2026-10-09', '09:00', '10:00', 200, 'SCHEDULED', 1),
 (1, 'Prop Making 101',   'Foam and thermoplastics basics', '2026-10-09', '10:00', '11:00', 25,  'SCHEDULED', 2),
 (1, 'Sketch Workshop',   'Figure drawing for beginners',   '2026-10-09', '13:00', '14:30', 4,   'SCHEDULED', 3),
 (1, 'Panel: Indie Comics', 'Creators discuss self-publishing', '2026-10-10', '11:00', '12:00', 60, 'SCHEDULED', 4),
 (1, 'Voice Acting Q&A',  'Audience questions',             '2026-10-10', '14:00', '15:00', 50,  'UNASSIGNED', NULL),
 (1, 'Closing Ceremony',  'Awards and farewells',           '2026-10-11', '16:00', '17:00', 200, 'UNASSIGNED', NULL);

-- Sketch Workshop (4 seats) is full with one attendee waitlisted, to demonstrate UC-5a and UC-6.
INSERT INTO registrations (attendee_id, event_id, status, registered_at) VALUES
 (1, 3, 'CONFIRMED',  '2026-09-01T09:00:00'),
 (2, 3, 'CONFIRMED',  '2026-09-01T09:05:00'),
 (3, 3, 'CONFIRMED',  '2026-09-01T09:10:00'),
 (4, 3, 'CONFIRMED',  '2026-09-01T09:15:00'),
 (5, 3, 'WAITLISTED', '2026-09-02T10:00:00'),
 (1, 2, 'CONFIRMED',  '2026-09-03T08:00:00');
