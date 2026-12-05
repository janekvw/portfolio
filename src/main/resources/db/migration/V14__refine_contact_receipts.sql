-- Update only the original seeded copy; preserve any customised replies.
UPDATE email_templates
SET body = E'Hello {{name}},\n\nThank you for reaching out. Your message has arrived safely, and I will get back to you as soon as I can.\n\nSpeak soon,\n{{site_name}}'
WHERE kind = 'receipt' AND language = 'en'
  AND body = E'Hello {{name}},\n\nThank you for reaching out. Your message has arrived safely, and I will get back to you as soon as I can.\n\nYour reference is {{reference}}.\n\nSpeak soon,\n{{site_name}}';

UPDATE email_templates
SET body = E'Hallo {{name}},\n\nBedankt dat je contact opneemt. Je bericht is goed aangekomen. Ik kom er zo snel mogelijk op terug.\n\nTot snel,\n{{site_name}}'
WHERE kind = 'receipt' AND language = 'nl'
  AND body = E'Hallo {{name}},\n\nBedankt dat je contact opneemt. Je bericht is goed aangekomen. Ik kom er zo snel mogelijk op terug.\n\nJe referentie is {{reference}}.\n\nTot snel,\n{{site_name}}';

-- Invalidate settings loaded before the migration, including unchanged custom copies.
UPDATE email_settings SET version = version + 1 WHERE id = 1;
