-- The demo users. This table lists the employees of the dataset that the user switcher offers, and the region that
-- each of them is responsible for. An application with real accounts uses the roles of the authenticated user
-- instead of this table.
CREATE TABLE scope_assignment (
    user_id INT PRIMARY KEY REFERENCES users (id),
    role_scope VARCHAR(16) NOT NULL
);
INSERT INTO scope_assignment (user_id, role_scope) VALUES (1, 'all'), (8, 'fi_ee'), (9, 'se_no'), (10, 'dk_de');
