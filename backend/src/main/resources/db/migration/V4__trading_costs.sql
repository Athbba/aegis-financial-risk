-- Additive: earlier versions ignore these columns, and gross_amount stays the settled amount.
ALTER TABLE portfolio ADD COLUMN cost_level varchar(8) NOT NULL DEFAULT 'NONE'
    CHECK (cost_level IN ('NONE', 'TYPICAL', 'HIGH'));
-- A null listed_price means the order executed at the listed close.
ALTER TABLE executed_order
    ADD COLUMN listed_price numeric(19,4) CHECK (listed_price > 0),
    ADD COLUMN fee numeric(19,2) NOT NULL DEFAULT 0 CHECK (fee >= 0),
    ADD COLUMN slippage numeric(19,2) NOT NULL DEFAULT 0 CHECK (slippage >= 0);
