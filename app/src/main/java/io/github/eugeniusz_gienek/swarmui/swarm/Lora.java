package io.github.eugeniusz_gienek.swarmui.swarm;

/** A LoRA in use. */
public final class Lora {
    /** Where it can be confined to, as SwarmUI numbers it. */
    public static final int[] PLACES = {0, 5, 1, 2, 3};

    public final String name;
    public double weight;
    public int confinement;

    public Lora(String name, double weight, int confinement) {
        this.name = name;
        this.weight = weight;
        this.confinement = confinement;
    }
}
