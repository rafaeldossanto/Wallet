-- Subscriptions on the credit cards. The monthly ones are computed from the card purchases on
-- every read, like the fixed expense suggestions; what lives here is what the user decided: the
-- monthly ones hidden as "not a subscription", and the annual ones marked by hand from a purchase.

-- A monthly subscription is told apart by its card and a keyed fingerprint (HMAC, see
-- DataCipher.fingerprint) of the purchases' description words, never the description itself,
-- which is encrypted in transactions. The same service on two cards is two subscriptions, so
-- hiding one does not hide the other. Hiding is undone by deleting the row.
CREATE TABLE hidden_card_subscriptions (
    id              UUID          PRIMARY KEY,
    user_id         UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    account_id      UUID          NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    description_key VARCHAR(64)   NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL
);
CREATE UNIQUE INDEX ux_hidden_card_subscriptions
    ON hidden_card_subscriptions (user_id, account_id, description_key);
-- The cascade from a deleted card looks rows up by account.
CREATE INDEX ix_hidden_card_subscriptions_account_id ON hidden_card_subscriptions (account_id);

-- An annual plan the user marked from a card purchase: the card statement cannot predict a charge that
-- comes once a year, so it is kept by hand. It holds a COPY of what it needs (name, amount, date
-- of the purchase, card) and the id of the purchase, without a foreign key: the retention job
-- deletes old transactions, and the mark has to outlive the purchase it came from. The next
-- renewal is computed from charged_on on every read, so nothing here goes stale.
-- name is the purchase's description, free text that says where the user spends: encrypted at
-- rest like transactions.description (v1: plus base64 of IV, text and tag, so VARCHAR(512) as
-- in fixed_expenses.name). One mark per purchase.
CREATE TABLE annual_subscriptions (
    id             UUID          PRIMARY KEY,
    user_id        UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    account_id     UUID          NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    transaction_id UUID          NOT NULL,
    name           VARCHAR(512)  NOT NULL,
    amount         NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    charged_on     DATE          NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL
);
CREATE UNIQUE INDEX ux_annual_subscriptions_transaction ON annual_subscriptions (user_id, transaction_id);
CREATE INDEX ix_annual_subscriptions_account_id ON annual_subscriptions (account_id);
