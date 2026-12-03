-- The order the user chose for their credit cards, so the cards screen and the home card list the
-- cards the way the user arranged them. A card is an account, so the order lives with banking.
--
-- One row per card the user placed: position 0 is the first. Saving the order replaces every row of
-- the user in one transaction, so there are no gaps to repair. A card without a row (one connected
-- after the order was saved, or left out of a partial list) is listed after the placed ones, by
-- created_at, which is also the whole order when the user has no rows at all. Nothing here is
-- personal data about the card itself, only where it sits in the list.
-- The primary key (user_id, account_id) already serves the lookup by user; a deleted card takes its
-- row with it, and that cascade looks rows up by account.
CREATE TABLE card_positions (
    user_id    UUID    NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    account_id UUID    NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    position   INTEGER NOT NULL CHECK (position >= 0),
    PRIMARY KEY (user_id, account_id)
);
CREATE INDEX ix_card_positions_account_id ON card_positions (account_id);
