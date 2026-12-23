<?php

declare(strict_types=1);

/**
 * SPDX-FileCopyrightText: 2026 Nextcloud GmbH and Nextcloud contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

namespace OCA\NocturnKalender\Db;

use JsonSerializable;
use OCP\AppFramework\Db\Entity;
use OCP\DB\Types;
use ReturnTypeWillChange;

/**
 * A single reminder of a NocTurn task, either a notification or an e-mail.
 * Mirrors Android's `TaskReminderEntity`, referenced by the owning task's
 * `uid` (not its numeric id), same pattern as {@see NocturnSubtask}.
 *
 * @method string getUid()
 * @method void setUid(string $uid)
 * @method string getUserId()
 * @method void setUserId(string $userId)
 * @method string getTaskUid()
 * @method void setTaskUid(string $taskUid)
 * @method int getMinutesBefore()
 * @method void setMinutesBefore(int $minutesBefore)
 * @method string getChannel()
 * @method void setChannel(string $channel)
 * @method string|null getEmailAddress()
 * @method void setEmailAddress(?string $emailAddress)
 * @method int getCreatedAt()
 * @method void setCreatedAt(int $createdAt)
 * @method int getUpdatedAt()
 * @method void setUpdatedAt(int $updatedAt)
 * @method int|null getDeletedAt()
 * @method void setDeletedAt(?int $deletedAt)
 */
class NocturnTaskReminder extends Entity implements JsonSerializable {
	/** @var string */
	protected $uid;

	/** @var string */
	protected $userId;

	/** @var string */
	protected $taskUid;

	/** @var int */
	protected $minutesBefore;

	/** @var string */
	protected $channel = 'notification';

	/** @var string|null */
	protected $emailAddress;

	/** @var int */
	protected $createdAt;

	/** @var int */
	protected $updatedAt;

	/** @var int|null */
	protected $deletedAt;

	public function __construct() {
		$this->addType('minutesBefore', Types::INTEGER);
		$this->addType('createdAt', Types::BIGINT);
		$this->addType('updatedAt', Types::BIGINT);
		$this->addType('deletedAt', Types::BIGINT);
	}

	#[\Override]
	#[ReturnTypeWillChange]
	public function jsonSerialize() {
		return [
			'uid' => $this->getUid(),
			'taskUid' => $this->getTaskUid(),
			'minutesBefore' => $this->getMinutesBefore(),
			'channel' => $this->getChannel(),
			'emailAddress' => $this->getEmailAddress(),
			'createdAt' => $this->getCreatedAt(),
			'updatedAt' => $this->getUpdatedAt(),
			'deletedAt' => $this->getDeletedAt(),
		];
	}
}
