-- The emails now use the website's retro pixel design; its accent is amber.
-- Only replace the original default, so a color chosen in the admin is kept.
UPDATE email_settings SET accent_color = '#f4a940', version = version + 1
WHERE id = 1 AND accent_color = '#acd1de';
