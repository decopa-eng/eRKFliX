package dev.jdtech.jellyfin.player.local.domain

/** Nonoverlapping 40-second windows, evenly spaced across the whole original
 * cue span. The first/last centers bracket every original cue endpoint.
 * Refuse whole-track correction if this is impossible without extrapolation. */
internal object SubtitleDriftWindows {
    private const val HALF = 20_000L
    fun centers(cues:List<SafeSubtitleCues.Cue>,durationMs:Long):List<Long>? {
        if(cues.isEmpty() || durationMs !in 160_000L..43_200_000L)return null
        if(cues.any{it.startMs<0 || it.endMs<=it.startMs || it.endMs>durationMs})return null
        val first=(cues.minOf{it.startMs}/100)*100
        val last=((cues.maxOf{it.endMs}+99)/100)*100
        val span=last-first
        if(first<HALF || last>durationMs-HALF || span<120_000)return null
        val count=(span/120_000+1).coerceIn(3,5).toInt()
        val centers=List(count){i->first+((span*i/(count-1))/100)*100}
        if(centers.first()!=first || centers.last()!=last ||
            centers.zipWithNext().any{(a,b)->b-a<2*HALF})return null
        return centers
    }
}
