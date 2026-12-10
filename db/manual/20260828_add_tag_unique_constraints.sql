-- Manual production migration for tag uniqueness.
--
-- 1. Both preflight queries MUST return zero rows. If they return rows, merge the
--    article associations into the retained tag and delete only the confirmed
--    later duplicate before continuing.
-- 2. This project deliberately does not run the migration at application startup.

SELECT LOWER(TRIM(tag_name)) AS normalized_name,
       COUNT(*) AS duplicate_count,
       GROUP_CONCAT(tag_id ORDER BY tag_id) AS tag_ids
FROM mayday_tag
WHERE tag_name IS NOT NULL
GROUP BY LOWER(TRIM(tag_name))
HAVING COUNT(*) > 1;

SELECT LOWER(TRIM(tag_url)) AS normalized_url,
       COUNT(*) AS duplicate_count,
       GROUP_CONCAT(tag_id ORDER BY tag_id) AS tag_ids
FROM mayday_tag
WHERE tag_url IS NOT NULL
GROUP BY LOWER(TRIM(tag_url))
HAVING COUNT(*) > 1;

ALTER TABLE mayday_tag
    ADD CONSTRAINT UK_MAYDAY_TAG_NAME UNIQUE (tag_name),
    ADD CONSTRAINT UK_MAYDAY_TAG_URL UNIQUE (tag_url);
