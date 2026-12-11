package org.aevora.pocket.memory;

/**
 * Optional semantic re-rank hook. Not used yet: the integrator will connect the on-device
 * embedding model and re-rank keyword hits by cosine similarity of these vectors.
 */
public interface Embedder {
    float[] embed(String text);
}
