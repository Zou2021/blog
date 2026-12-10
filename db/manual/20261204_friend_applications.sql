-- Existing installations. Pending submissions are isolated from published links, including during rollback.
CREATE TABLE IF NOT EXISTS mayday_link_application (
    application_id INT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    link_name VARCHAR(255) NOT NULL,
    link_url VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    link_logo VARCHAR(255) NOT NULL,
    link_describe VARCHAR(255) NOT NULL,
    UNIQUE KEY uk_friend_application_url (link_url)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- An approved name or description may include emoji.
ALTER TABLE mayday_link CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
UPDATE mayday_menu SET menu_name='留言' WHERE menu_url='/links' AND menu_name='友链';
INSERT INTO mayday_menu (menu_name, menu_url, menu_target, menu_sort)
SELECT '友链', '/friends', '_self', COALESCE(MAX(menu_sort),0)+1 FROM mayday_menu
HAVING COUNT(CASE WHEN menu_url='/friends' THEN 1 END)=0;
