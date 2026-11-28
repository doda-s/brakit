package com.brakit.match.model;

// One of the two team slots of a match, identified by its place in the bracket; side is 1 or 2
public record Slot(int round, int position, int side) {}
