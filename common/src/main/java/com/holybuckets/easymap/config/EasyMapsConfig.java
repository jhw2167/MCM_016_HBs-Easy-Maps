package com.holybuckets.easymap.config;

import com.holybuckets.easymap.Constants;
import net.blay09.mods.balm.api.config.reflection.Comment;
import net.blay09.mods.balm.api.config.reflection.Config;
import net.blay09.mods.balm.api.config.reflection.NestedType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Config(Constants.MOD_ID)
public class EasyMapsConfig {

    @Comment("devMode==true logs structure reveal and chunk priming results")
    public boolean devMode = false;

    @Comment("Structures a cartography table reveals on a map, as structure_id=icon_id. Icon ids are row*100+column on the hbs_easymap structure_icons sheet: 0-15 Easy Maps, 100-115 common, 200-215 rare, 300-315 epic, 400-415 legendary. Omit =icon_id to use the vanilla red X")
    @NestedType(String.class)
    public List<String> revealableStructures = new ArrayList<>(Arrays.asList(
        "minecraft:village_plains=0",
        "minecraft:village_desert=1",
        "minecraft:village_savanna=2",
        "minecraft:village_snowy=3",
        "minecraft:village_taiga=4",
        "minecraft:pillager_outpost=5",
        "minecraft:desert_pyramid=6",
        "minecraft:jungle_pyramid=7",
        "minecraft:swamp_hut=8",
        "minecraft:igloo=9",
        "minecraft:monument=10",
        "minecraft:mansion=11",
        "minecraft:ancient_city=12",
        "minecraft:trail_ruins=13",
        "totw_modded:ocean=14",
        "totw_modded:regular=14",
        "totw_modded:desert=14",
        "totw_modded:ice=14",
        "totw_modded:derelict=14",
        "totw_modded:derelict_grass=14",
        "totw_modded:jungle=14",
        "totw_modded:badlands=14",
        "totw_modded:ocean_warm=14"
    ));

    @Comment("Mobs seen within 64 blocks of a player mark their chunk on maps, as entity_id=icon_id with the same icon ids as revealableStructures. Omit =icon_id to use the vanilla red X")
    @NestedType(String.class)
    public List<String> mobIcons = new ArrayList<>(Arrays.asList(
        "minecraft:slime"
    ));

    @Comment("Biomes marked on maps once a player has been within 32 blocks, as biome_id=icon_id with the same icon ids as revealableStructures. Omit =icon_id to use the vanilla red X")
    @NestedType(String.class)
    public List<String> biomeIcons = new ArrayList<>(Arrays.asList(
        "minecraft:dripstone_caves"
    ));

    @Comment("Maximum structure icons placed on a single map. Nearest to the map center win")
    public int maxIconsPerMap = 24;

    @Comment("Minimum block height a player must stand at to scout an area with a cartography table. Players within 32 blocks of a cartography structure may scout at any height")
    public int minBlockHeightCartographyScout = 192;

    @Comment("Structure ids that get a cartography table placed beside a chest for scouting the land")
    @NestedType(String.class)
    public Set<String> cartographyStructures = new LinkedHashSet<>(Arrays.asList(
        "totw_modded:ocean",
        "totw_modded:regular",
        "totw_modded:desert",
        "totw_modded:ice",
        "totw_modded:derelict",
        "totw_modded:derelict_grass",
        "totw_modded:jungle",
        "totw_modded:badlands",
        "totw_modded:ocean_warm",
        "totw_modded:cavum_tenebrae",
        "minecraft:shipwreck",
        "minecraft:shipwreck_beached"
    ));

    @Comment("Large structure ids. Within 80 blocks horizontally and 32 blocks vertically, these take priority on the map overlay over smaller structures")
    @NestedType(String.class)
    public List<String> largeStructures = new ArrayList<>(Arrays.asList(
        "minecraft:village_plains",
        "minecraft:village_desert",
        "minecraft:village_savanna",
        "minecraft:village_snowy",
        "minecraft:village_taiga",
        "nova_structures:village_jungle",
        "nova_structures:village_swamp",
        "terralith:fortified_village",
        "terralith:fortified_desert_village",
        "cataclysm:abandoned_village",
        "cataclysm:desert_occupied_village",
        "towns_and_towers:village_badlands",
        "towns_and_towers:village_beach",
        "towns_and_towers:village_birch_forest",
        "towns_and_towers:village_flower_forest",
        "towns_and_towers:village_forest",
        "towns_and_towers:village_grove",
        "towns_and_towers:village_jungle",
        "towns_and_towers:village_meadow",
        "towns_and_towers:village_mushroom_fields",
        "towns_and_towers:village_ocean",
        "towns_and_towers:village_old_growth_taiga",
        "towns_and_towers:village_savanna_plateau",
        "towns_and_towers:village_snowy_slopes",
        "towns_and_towers:village_snowy_taiga",
        "towns_and_towers:village_sparse_jungle",
        "towns_and_towers:village_sunflower_plains",
        "towns_and_towers:village_swamp",
        "towns_and_towers:village_wooded_badlands",
        "towns_and_towers:exclusives/village_classic",
        "towns_and_towers:exclusives/village_iberian",
        "towns_and_towers:exclusives/village_mediterranean",
        "towns_and_towers:exclusives/village_nilotic",
        "towns_and_towers:exclusives/village_piglin",
        "towns_and_towers:exclusives/village_rustic",
        "towns_and_towers:exclusives/village_swedish",
        "towns_and_towers:exclusives/village_tudor",
        "hbs_challenge_temple:challenge_temple"
    ));


}
