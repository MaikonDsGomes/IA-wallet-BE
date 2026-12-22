CREATE TABLE pagamento_checkout (
    id CHAR(36) NOT NULL PRIMARY KEY,
    usuario_id BIGINT NOT NULL,
    plano_codigo VARCHAR(50) NOT NULL,
    valor_centavos INT NOT NULL,
    moeda CHAR(3) NOT NULL,
    stripe_session_id VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NULL,
    checkout_url TEXT NULL,
    estado VARCHAR(20) NOT NULL,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    pago_em TIMESTAMP NULL,
    UNIQUE KEY uk_pagamento_stripe_session (stripe_session_id),
    KEY idx_pagamento_usuario (usuario_id, estado),
    CONSTRAINT fk_pagamento_usuario FOREIGN KEY (usuario_id) REFERENCES usuario(id) ON DELETE CASCADE
) ENGINE=InnoDB;
