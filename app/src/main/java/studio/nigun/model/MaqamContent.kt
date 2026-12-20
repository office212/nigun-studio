package studio.nigun.model

/** Placeholder: replaced by the maqam theory work. */
internal object MaqamContent {
    fun build(): List<MaqamInfo> = emptyList()
    fun jins(): List<JinsSpec> = emptyList()
    fun tuning(m: MaqamInfo, root: Int, school: TuningSchool, descending: Boolean): FloatArray = m.scale.tuningCents(root)
}
