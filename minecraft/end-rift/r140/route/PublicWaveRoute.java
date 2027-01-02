package me.copimine.fabric.event;

import me.copimine.endevent.domain.EventPhase;

/** The public route is I–VI; the final Echo uses the pre-existing internal VII identity. */
public final class PublicWaveRoute {
    public static final int COUNT = 6;
    private PublicWaveRoute() {}
    public static int command(int publicWave) {
        return publicWave>=1 && publicWave<=COUNT ? (publicWave==COUNT?7:publicWave) : -1;
    }
    public static int number(int persistedWave) {
        if(persistedWave==6) return 0; // historical Ram slot, explicitly not a public numbered wave
        return persistedWave==7 || persistedWave==8 ? COUNT : persistedWave;
    }
    public static String phase(EventPhase phase) {
        if(phase==EventPhase.WAVE_7)return "WAVE_6";
        if(phase==EventPhase.WAVE_6||phase==EventPhase.INTERMISSION_6)return "ARCHIVED_RAM";
        return phase.name();
    }
    public static String routeHint(int internal) {
        if(internal==8)return "Бой уже идёт · босс Разлома";
        if(internal==6)return "Архивная попытка · требуется восстановление";
        return "Бой уже идёт · волна "+number(internal);
    }
    /** Keep media asset IDs and playback machinery unchanged. Only public command names change. */
    public static String musicInput(String normalized) {
        return switch(normalized) {
            case "6" -> "7";
            case "wave_6" -> "wave_7";
            case "7", "wave_7" -> "unavailable_archived_number";
            default -> normalized;
        };
    }
    public static String musicLabel(String asset) {
        return "end_rift/wave_7".equals(asset)?"end_rift/wave_6":asset;
    }
    public static String title(int internal,String original) {
        return internal==7?"Личное Эхо":original;
    }
}
