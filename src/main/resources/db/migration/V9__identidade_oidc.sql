CREATE TABLE usuario_identidade_oidc (
    emissor VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    subject VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    usuario_id BIGINT NOT NULL,
    PRIMARY KEY (emissor, subject),
    UNIQUE KEY uk_usuario_identidade_oidc (emissor, usuario_id),
    CONSTRAINT fk_identidade_oidc_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id) ON DELETE CASCADE
) ENGINE=InnoDB;
