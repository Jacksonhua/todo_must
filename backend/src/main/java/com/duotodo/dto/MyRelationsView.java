package com.duotodo.dto;

import java.util.List;

/**
 * 我的关系列表。分成两组，因为两组里"对方"的身份相反。
 *
 * @param asSupervised 我作为被监督者的关系
 * @param asSupervisor 我作为监督者的关系
 */
public record MyRelationsView(List<AsSupervisedView> asSupervised, List<AsSupervisorView> asSupervisor,
                              List<BrokenRelationView> broken) {
}
