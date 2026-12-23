/**
 * SPDX-FileCopyrightText: 2026 Nextcloud GmbH and Nextcloud contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

/**
 * A single checklist item of a NocturnTask, referenced by the task's uid.
 * Mirrors the server entity in lib/Db/NocturnSubtask.php.
 *
 * @class
 */
export default class NocturnSubtask {

	constructor(data = {}) {
		/** @member {?string} */
		this.uid = data.uid ?? null
		/** @member {string} */
		this.taskUid = data.taskUid ?? ''
		/** @member {string} */
		this.title = data.title ?? ''
		/** @member {boolean} */
		this.completed = data.completed ?? false
		/** @member {number} */
		this.sortOrder = data.sortOrder ?? 0
		/** @member {?number} */
		this.createdAt = data.createdAt ?? null
		/** @member {?number} */
		this.updatedAt = data.updatedAt ?? null
		/** @member {?number} */
		this.deletedAt = data.deletedAt ?? null
	}

	/**
	 * @return {NocturnSubtask}
	 */
	clone() {
		return new NocturnSubtask({ ...this })
	}
}
