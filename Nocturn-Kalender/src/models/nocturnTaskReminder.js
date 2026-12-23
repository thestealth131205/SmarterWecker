/**
 * SPDX-FileCopyrightText: 2026 Nextcloud GmbH and Nextcloud contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

/**
 * A single reminder (notification or e-mail) of a NocturnTask, referenced
 * by the task's uid. Mirrors the server entity in lib/Db/NocturnTaskReminder.php.
 *
 * @class
 */
export default class NocturnTaskReminder {

	constructor(data = {}) {
		/** @member {?string} */
		this.uid = data.uid ?? null
		/** @member {string} */
		this.taskUid = data.taskUid ?? ''
		/** @member {number} */
		this.minutesBefore = data.minutesBefore ?? 30
		/** @member {string} 'notification' or 'email' */
		this.channel = data.channel ?? 'notification'
		/** @member {?string} */
		this.emailAddress = data.emailAddress ?? null
		/** @member {?number} */
		this.createdAt = data.createdAt ?? null
		/** @member {?number} */
		this.updatedAt = data.updatedAt ?? null
		/** @member {?number} */
		this.deletedAt = data.deletedAt ?? null
	}

	/**
	 * @return {NocturnTaskReminder}
	 */
	clone() {
		return new NocturnTaskReminder({ ...this })
	}
}
