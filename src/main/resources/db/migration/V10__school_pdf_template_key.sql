-- a chave no S3 do template do caderno da escola (decisao 6); NULL usa o template do jar. O CHECK impede que um UPDATE
-- feito a mao aponte para um caderno entregue, em schools/
ALTER TABLE school ADD COLUMN pdf_template_key VARCHAR(255);
ALTER TABLE school ADD CONSTRAINT ck_school_pdf_template_key CHECK (pdf_template_key LIKE 'templates/%');
