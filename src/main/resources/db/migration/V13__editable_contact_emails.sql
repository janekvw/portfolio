ALTER TABLE contact_messages ADD COLUMN language VARCHAR(2) NOT NULL DEFAULT 'en'
    CHECK (language IN ('en','nl'));
ALTER TABLE contact_messages ADD COLUMN receipt_sent_at TIMESTAMPTZ;

CREATE TABLE email_settings (
    id INTEGER PRIMARY KEY CHECK (id=1),
    version BIGINT NOT NULL DEFAULT 0,
    brand_name VARCHAR(80) NOT NULL,
    accent_color VARCHAR(7) NOT NULL
);
INSERT INTO email_settings(id,brand_name,accent_color) VALUES(1,'JANEK','#acd1de');

CREATE TABLE email_templates (
    kind VARCHAR(10) NOT NULL CHECK (kind IN ('owner','receipt')),
    language VARCHAR(2) NOT NULL CHECK (language IN ('en','nl')),
    subject VARCHAR(200) NOT NULL,
    preheader VARCHAR(250) NOT NULL,
    heading VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    footer VARCHAR(1000) NOT NULL,
    PRIMARY KEY (kind,language)
);

INSERT INTO email_templates(kind,language,subject,preheader,heading,body,footer) VALUES
('owner','en','New website contact message from {{name}}',
 'A new conversation starts here.','A new hello.',
 E'You have received a message from {{name}}.\n\nEmail: {{email}}\nReference: {{reference}}\n\n{{message}}',
 'Reply to this email to get in touch with the visitor.'),
('owner','nl','Nieuw contactbericht van {{name}}',
 'Een nieuw gesprek begint hier.','Een nieuw bericht.',
 E'Je hebt een bericht ontvangen van {{name}}.\n\nE-mail: {{email}}\nReferentie: {{reference}}\n\n{{message}}',
 'Beantwoord deze e-mail om contact op te nemen met de bezoeker.'),
('receipt','en','Thanks for your message, {{name}}',
 'Your message has arrived safely.','Thanks for saying hello.',
 E'Hello {{name}},\n\nThank you for reaching out. Your message has arrived safely, and I will get back to you as soon as I can.\n\nYour reference is {{reference}}.\n\nSpeak soon,\n{{site_name}}',
 'You received this confirmation because your email address was used on the contact form. If that was not you, you can ignore this email.'),
('receipt','nl','Bedankt voor je bericht, {{name}}',
 'Je bericht is goed aangekomen.','Bedankt voor je bericht.',
 E'Hallo {{name}},\n\nBedankt dat je contact opneemt. Je bericht is goed aangekomen. Ik kom er zo snel mogelijk op terug.\n\nJe referentie is {{reference}}.\n\nTot snel,\n{{site_name}}',
 'Je ontvangt deze bevestiging omdat je e-mailadres is ingevuld op het contactformulier. Was jij dat niet? Dan kun je deze e-mail negeren.');

-- Only new submissions enqueue confirmations. Never email historical visitors.
