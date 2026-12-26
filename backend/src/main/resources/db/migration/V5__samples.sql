-- Invented rows for a public demo. They are replaced on every start; real rows are never marked.
alter table design add column sample boolean not null default false;
alter table test_drive_request add column sample boolean not null default false;
