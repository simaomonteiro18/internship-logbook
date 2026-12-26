package com.simaomonteiro.internshiplogbook.school;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "school")
public class School {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    // a chave no S3 do template do caderno; null usa o do jar (decisao 6)
    @Column(name = "pdf_template_key")
    private String pdfTemplateKey;

    protected School() {
    }

    public School(String name) {
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getPdfTemplateKey() {
        return pdfTemplateKey;
    }
}
