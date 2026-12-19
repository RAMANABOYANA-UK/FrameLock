package com.framelock.app

import com.framelock.core.model.ShotPlan
import com.framelock.core.model.SubjectFocus

/** Map a rehearsed shot to a camera framing guide, including older plans. */
internal fun captureGuideId(shot: ShotPlan): String {
    if (shot.shotTypeId == "reverse" && shot.subject != SubjectFocus.BOTH) {
        return shot.shotSize.name.lowercase()
    }
    return shot.shotTypeId.ifBlank {
        if (shot.subject == SubjectFocus.BOTH) "master" else shot.shotSize.name.lowercase()
    }
}
