package com.cashcanvas.transaction.service;

import com.cashcanvas.statement.parser.ParsedRow;

/** A parsed row plus its canonical narration and duplicate-check hash, ready to insert. */
public record HashedRow(ParsedRow row, String canonicalNarration, String hash) {
}
