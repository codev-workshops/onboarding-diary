import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { RecruitsService } from './recruits.service.js';
import { RecruitsController, UsersController } from './users.controller.js';
import { UsersService } from './users.service.js';

@Module({
  imports: [AuthModule],
  controllers: [UsersController, RecruitsController],
  providers: [UsersService, RecruitsService],
})
export class UsersModule {}
