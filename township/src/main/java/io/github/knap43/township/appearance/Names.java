package io.github.knap43.township.appearance;

import java.util.Random;
import java.util.UUID;

/** Given and family names for villagers, chosen from the UUID so every side agrees. */
public final class Names {
    private static final String[] FEMALE = {
            "Ada", "Aiko", "Alba", "Amara", "Anya", "Asha", "Beatrix", "Bryony", "Carmen", "Celia",
            "Dagny", "Dalia", "Edda", "Elin", "Esme", "Farah", "Freya", "Greta", "Hana", "Hazel",
            "Ida", "Ilse", "Ines", "Iris", "Jana", "Juno", "Kaia", "Keziah", "Lena", "Lior",
            "Liv", "Mabel", "Maren", "Mila", "Mira", "Nadia", "Nell", "Noor", "Olga", "Petra",
            "Priya", "Quilla", "Rhea", "Rosa", "Runa", "Saoirse", "Selma", "Sigrid", "Tamsin", "Thea",
            "Una", "Vera", "Wren", "Yara", "Ysolde", "Zara", "Zofia", "Odile", "Fenna", "Lumi"
    };
    private static final String[] MALE = {
            "Aldo", "Arlo", "Arvid", "Bastian", "Bram", "Cael", "Casimir", "Darius", "Desmond", "Emil",
            "Eamon", "Felix", "Florin", "Gideon", "Gunnar", "Hamid", "Hugo", "Ivo", "Jonas", "Joaquin",
            "Kai", "Kenji", "Lars", "Leif", "Linus", "Lorcan", "Matteo", "Milo", "Nils", "Niko",
            "Oskar", "Otto", "Pavel", "Pim", "Quentin", "Rafael", "Ravi", "Rowan", "Sami", "Silas",
            "Sven", "Tariq", "Teodor", "Tobin", "Ugo", "Vidar", "Viktor", "Wendel", "Yusuf", "Zeno",
            "Anselm", "Bertil", "Corin", "Dorian", "Edwin", "Fergus", "Halvard", "Ilias", "Jory", "Mattias"
    };
    private static final String[] FAMILY = {
            "Ashby", "Barrow", "Birchwood", "Brook", "Carver", "Cole", "Dale", "Draper", "Elm", "Fairweather",
            "Fenwick", "Fletcher", "Ford", "Glen", "Green", "Hale", "Hart", "Heath", "Hollow", "Holt",
            "Kettle", "Lark", "Lowe", "Marsh", "Mason", "Meadows", "Miller", "Moor", "Oakes", "Penn",
            "Quarry", "Reed", "Rook", "Rowe", "Sawyer", "Shaw", "Stone", "Thatcher", "Thorne", "Tilly",
            "Vale", "Wade", "Ward", "Wells", "Weaver", "West", "Whitlock", "Wilde", "Wood", "Wren",
            "Abara", "Lindqvist", "Moreau", "Novak", "Okafor", "Petrov", "Sato", "Silva", "Varga", "Yilmaz"
    };

    private Names() {
    }

    public static String of(UUID uuid) {
        Random r = VillagerLooks.random(uuid, 0x4A3EL);
        String[] given = VillagerLooks.isFemale(uuid) ? FEMALE : MALE;
        return given[r.nextInt(given.length)] + " " + FAMILY[r.nextInt(FAMILY.length)];
    }
}
